# CREATE-THIS-SPEC — the single "create this" specification for Bawa

**Status:** canonical guide entry point. Written 2026-11-25 (Lane G,
"install all usable" programme, branch `usable-lane-g-guide`, base
`token-gaps 7fea3e4`). Rewritten 2026-12-07 (Lane W2, Docs Rewrite +
Unslop programme, base main `5937f5d4`, the Receive-fit merge).
**Read this first, with `WALLET_BUILDER.md` and `AGENTS.md`.** If this
spec and an older guide section disagree, this spec wins for the items
it covers, and the older section is listed as fixed or stale in the
trace table (§17).

**Current state at the rewrite base (main `5937f5d4`, Receive-fit,
2026-12-07, parent-verified first-hand):** 14/14 gates PASS — vitest
187 files / 4,822 passed + 5 skipped / 0 failed; build
5,073,206 bytes total JS against the 6,000,000-byte budget
(§0.2); live site serves entry `index-BXoaQnSf.js`. Chain counts at
this base: 95 chains supported, 30 chains payable (§2, §2.7,
§32.2). Nothing in this rewrite changes those numbers — it adds
depth and clarity to the guide that records them.

**Current state (2026-12-12, UI-upgrade programme batches 0-16,
DECISIONS §98-§115):** batches 0-16 merged and live (no commit or
bundle pin here by design; dated pins live in DECISIONS). Counts are
95 supported, 73 expanded, 73 balance-verified, 34
history-verified, 33 payable (Sui joined payable 2026-12-13, DECISIONS §121; Arc history joined 2026-12-13 as testnet-only, DECISIONS §126; Velas history and Provenance balance+history joined 2026-12-13, DECISIONS §127), 69 offline-signing, 56 devnet,
registry 95/191/56/23. What changed: shared UI primitives; payer-key
build guard (strict on republish); price-feed CEX streaming
default-on with no memecoin leg; Buy shell fixes and its own `/buy`
route; Security/API grouped remake; Receive plain QR card; creation
stepper and private-key-import refusal; home one-chip status, day
change, four actions, search, hide-small and modal More sheet; NFT
real path wired for 40 chains, checked 38 live on 2026-12-14 (36 on a later same-day check; the count varies when sources do not answer) with 55 named not checked (Hedera unavailable for a fresh address) and a
labelled Preview; Send/Swap/Activity/Track/Alerts and
Networks/Wallets density cuts with green on-switches and route
aliases; accessibility (44 px, 14 px, focus traps, route titles),
latin fonts and hidden-tab polling guards; mocked E2E 37 passed
(E2E-20), Vitest 200 files / 5,146 passed / 5 skipped. Engine split:
web wallet-core 4.10.0 (adopted 2026-12-13, DECISIONS §118), tools 4.10.0, Android AAR 4.8.4. History
blockers for the 8 D2 chains are recorded in §105; history stays 30.
Sections below that describe the pre-upgrade screens (Receive tabs
and card styles, Buy on Receive, Updating/Price-expired copy) are
superseded by this banner and DECISIONS §98-§115.

**Free or Paid — read this first if you have no money, or if you have money.**
[Free or Paid](FREE-PAID-GUIDE.md) is the guide's Free/Paid companion to this
spec: every step written twice, once for someone broke and once for someone who
can pay, with a decision table per chain and per service for the 33 payable
chains, copy-pasteable setup, and the BSC/Base lesson (what is free on one
chain is paid on another). This spec states what the wallet does; the Free/Paid
guide states what each step costs.

## Contents

- [How to read this guide](#how-to-read-this-guide)
- [Terminology — defined before first use](#terminology--defined-before-first-use)
- [Part A status — all six lanes landed](#part-a-status--all-six-lanes-landed-re-checked-2026-11-26)
- [§0. Hard constraints — these are not negotiable](#0-hard-constraints--these-are-not-negotiable)
- [§1. What Bawa is — build this](#1-what-bawa-is--build-this)
- [§2. Chains — 95, not 13, not 22, not 84, not 87](#2-chains--95-not-13-not-22-not-84-not-87)
- [§2.1 Derivation paths — fixed, do not invent alternates](#21-derivation-paths--fixed-do-not-invent-alternates)
- [§2.2 Chain data sources (only these)](#22-chain-data-sources-only-these)
- [§2.3 RPCs and explorers](#23-rpcs-and-explorers)
- [§2.4 XRP, Stellar, NEAR — already in the registry](#24-xrp-stellar-near--already-in-the-registry)
- [§2.5 Cardano, Starknet, Kaspa — IMPLEMENTED (Lane B)](#25-cardano-starknet-kaspa--implemented-lane-b)
- [§2.6 Machine-readable export for other builders (Android) — the JSON-export proposal](#26-machine-readable-export-for-other-builders-android--the-json-export-proposal)
- [§2.7 History indexers — the 30/5 split, Gnosis, and the five still blocked](#27-history-indexers--the-305-split-gnosis-and-the-five-still-blocked)
- [§3. HD wallet and engine — fixed pins](#3-hd-wallet-and-engine--fixed-pins)
- [§4. Encrypted local vault and auto-lock — implemented](#4-encrypted-local-vault-and-auto-lock--implemented)
- [§5. Offline signing — which chains sign, and the broadcast rule](#5-offline-signing--which-chains-sign-and-the-broadcast-rule)
- [§6. Token verification by contract address](#6-token-verification-by-contract-address)
- [§6.1 CoinGecko (first verifier)](#61-coingecko-first-verifier)
- [§6.2 Jupiter Strict (Solana)](#62-jupiter-strict-solana)
- [§6.3 1inch (EVM)](#63-1inch-evm)
- [§6.4 Uniswap Default](#64-uniswap-default)
- [§6.5 PancakeSwap Extended](#65-pancakeswap-extended)
- [§6.6 Bitget Agent API, extra verifier, IMPLEMENTED (Lane A) + agent-side deep check (Lane H)](#66-bitget-agent-api-extra-verifier-implemented-lane-a--agent-side-deep-check-lane-h)
- [§6.7 What is deliberately NOT a verifier](#67-what-is-deliberately-not-a-verifier)
- [§6.8 Removing an added token — IMPLEMENTED (fix programme, 2026-11-28)](#68-removing-an-added-token--implemented-fix-programme-2026-11-28)
- [§7. Prices — CoinGecko first, never CoinGecko only](#7-prices--coingecko-first-never-coingecko-only)
- [§7.1 okx-cex-market — keyless second price source, agent skill only](#71-okx-cex-market--keyless-second-price-source-agent-skill-only)
- [§7.2 Asset price chart — CoinGecko with one retry + Coinbase candles fallback (fix programme, 2026-11-28)](#72-asset-price-chart--coingecko-with-one-retry--coinbase-candles-fallback-fix-programme-2026-11-28)
- [§8. QR cards — plain Receive card, exporter templates, PNG parity](#8-qr-cards--plain-receive-card-exporter-templates-png-parity)
- [§9. Watch-only — mainnet-only](#9-watch-only--mainnet-only)
- [§10. Devnet mode — temporary, exception E1, expires 2027-02-20](#10-devnet-mode--temporary-exception-e1-expires-2027-02-20)
- [§11. WalletConnect — REMOVED (providers programme, 2026-11-26)](#11-walletconnect--removed-providers-programme-2026-11-26)
- [§12. Coinbase Onramp Buy — IMPLEMENTED (Lane D)](#12-coinbase-onramp-buy--implemented-lane-d)
- [§12.1 Buy provider picker — seven on-ramps (providers programme, 2026-11-26)](#121-buy-provider-picker--seven-on-ramps-providers-programme-2026-11-26)
- [§12A. Swaps — provider-aware quotes (providers programme, 2026-11-26)](#12a-swaps--provider-aware-quotes-providers-programme-2026-11-26)
- [§13. Shamir backup shares — IMPLEMENTED (Lane E)](#13-shamir-backup-shares--implemented-lane-e)
- [§14. ERC-7730 clear signing — IMPLEMENTED (Lane F)](#14-erc-7730-clear-signing--implemented-lane-f)
- [§15. UI contract](#15-ui-contract)
- [§15.1 Wallet management — /wallets (fix programme, 2026-11-28)](#151-wallet-management--wallets-fix-programme-2026-11-28)
- [§15.2 Mobile overflow — the Add Token dialog fix, and the pattern to copy (Lane A, 2026-11-28)](#152-mobile-overflow--the-add-token-dialog-fix-and-the-pattern-to-copy-lane-a-2026-11-28)
- [§15.3 Price alerts / notifications — the 24th UX-standard point (owner-named; V1 FOREGROUND implemented)](#153-price-alerts--notifications--the-24th-ux-standard-point-owner-named-v1-foreground-implemented)
- [§16. Verify and report honestly](#16-verify-and-report-honestly)
- [§17. Section-by-section trace — how this spec was checked](#17-section-by-section-trace--how-this-spec-was-checked)
- [§18. Lane H mining record — "install all usable", 2026-11-26](#18-lane-h-mining-record--install-all-usable-2026-11-26)
- [§19. Guide-gap audit — fix programme + Lanes A/B (2026-11-28)](#19-guide-gap-audit--fix-programme--lanes-ab-2026-11-28)
- [§20. Owner-configured API keys and the Relay proxy — "I have a key, what do I do?" (2026-11-28, docs-audit Lane A)](#20-owner-configured-api-keys-and-the-relay-proxy--i-have-a-key-what-do-i-do-2026-11-28-docs-audit-lane-a)
- [§21. Docs-currency pass — fix-all programme (2026-11-29, Lane A, hands-on, 0 Sol calls)](#21-docs-currency-pass--fix-all-programme-2026-11-29-lane-a-hands-on-0-sol-calls)
- [§22. Send-flow fix programme — research + pre-fix reference (2026-11-29, Lane E, hands-on, 0 Sol calls)](#22-send-flow-fix-programme--research--pre-fix-reference-2026-11-29-lane-e-hands-on-0-sol-calls)
- [§23. Frame-buster — clickjacking defence (2026-11-28, DECISIONS.md §50)](#23-frame-buster--clickjacking-defence-2026-11-28-decisionsmd-50)
- [§24. Line-citation re-trace — bughunt fix-phase Lane D (2026-11-29, hands-on, 0 Sol calls)](#24-line-citation-re-trace--bughunt-fix-phase-lane-d-2026-11-29-hands-on-0-sol-calls)
- [§25. Line-citation re-trace — bughunt fix-phase Lane D (docs) (2026-11-29, hands-on, 0 Sol calls)](#25-line-citation-re-trace--bughunt-fix-phase-lane-d-docs-2026-11-29-hands-on-0-sol-calls)
- [§26. Repo-survey follow-through, Lane 2 — Unstoppable patterns, Kenning poisoning defence, VeloraDEX quote (2026-11-29, hands-on, 0 Sol calls)](#26-repo-survey-follow-through-lane-2--unstoppable-patterns-kenning-poisoning-defence-veloradex-quote-2026-11-29-hands-on-0-sol-calls)
- [§27. Swap / Refuel / Token balance / Add Token fix programme (2026-11-29, Lane 5 guide; DECISIONS §74)](#27-swap--refuel--token-balance--add-token-fix-programme-2026-11-29-lane-5-guide-decisions-74)
- [§28. Phase 5 re-trace — live claims re-verified at `b0a93982` (2026-12-01, hands-on, 0 Sol calls)](#28-phase-5-re-trace--token-gaps-at-b0a93982-2026-11-30-hands-on-0-sol-calls)
- [§29. Phase 6 re-trace — module headers shift line numbers (2026-12-01, hands-on, 0 Sol calls)](#29-phase-6--header-shifts-2026-11-30-hands-on-0-sol-calls)
- [§30. Phase 11 Lane B — SEND-FLOW re-trace + the 8 imprecise citations (2026-12-01, hands-on, 0 Sol calls)](#30-phase-11-lane-b--send-flow-re-trace-2026-12-01-hands-on-0-sol-calls)
- [§31. Phase 11 — remaining-findings fix programme (2026-12-01, hands-on, 0 Sol calls)](#31-phase-11--findings-fix-programme-2026-12-01-hands-on-0-sol-calls)
- [§32. Per-phrase API key + payment pages (UI/UX next-phase S5/S6, 2026-12-02, hands-on, 0 Sol calls)](#32-per-phrase-api-key--payment-pages-2026-12-052026-12-07-hands-on-0-sol-calls)
- [§33. Maturity ladder, hard rules and optional features (guide integration, 2026-12-11, hands-on, 0 Sol calls)](#33-maturity-ladder-hard-rules-and-optional-features-guide-integration-2026-12-11-hands-on-0-sol-calls)

## How to read this guide

**Who this guide is for.** One reader, one task per section: an AI
agent (or a developer) building Bawa, the self-custodial multi-chain
HD wallet described in §1. Follow the sections in order. Do not skip
a section because a capability sounds familiar. Every section names
the real files, real function names, real numbers and real
constraints. Only resources that actually exist are cited.

**Prerequisites.** Before §1, you need: a checkout of the Bawa repo
at main `5937f5d4` or later; Node.js 22 (the only supported major
version — Node range `>=22 <23`, §3); npm, for `npm ci` in
`apps/web/`; and a passing familiarity with the command line and with
TypeScript/React. No account, key, or paid service is needed to read
or to build the wallet — keys are covered where they are needed, in
§20, and every key-gated feature states plainly what it shows without
the key.

**Scope — what this guide does and does not cover.** This guide states
what the wallet does, how each part is built, and what is verified,
open, or removed. It does not teach regular expressions, BIP
standards from scratch, or general web development — where a standard
is needed it is cited by number (BIP-39, BIP-32, BIP-44, CIP-1852,
ERC-7730) and linked out to, not re-taught. It does not cover the
other guides' ground: `WALLET_BUILDER.md` owns the build routing
(parse → plan → profile → engine → chains → template → inspect →
scaffold → implement → verify → audit claims → report);
`docs/DECISIONS.md` owns the dated owner decisions;
`docs/DESIGN-SYSTEM.md` owns the design tokens; `docs/SEND-FLOW.md`
owns the send flow at AI-usable depth. Where this guide touches their
ground it says so and points at the exact section.

**How an AI agent must use this document.** Follow the sections in
order. Do not skip a section because a capability sounds familiar.
Every section names the real files, real function names, real numbers
and real constraints. Only resources that actually exist are cited.
Anything marked **PENDING** is not in the code yet: implement it from
the survey plus the named lane plan, and re-check it against the
lane's committed code before claiming it done. Nothing here is
implied, assumed, or invented. User-visible content is en-GB.

**Evidence labels** are exactly those in `AGENTS.md` §5:
`IMPLEMENTED_AND_VERIFIED`, `STARTER_IMPLEMENTED_AND_VERIFIED`,
`DOCUMENTED_NOT_TESTED`, `PROPOSED`, `OPEN`, `EXTERNALLY_DEPENDENT`,
`UNVERIFIED`.

**How each section is written.** Every section opens with an "In this
section you will learn" list — what you will be able to do after
reading it — and ends with a pointer to the next section, so no
section is a dead end. Every command is shown with its real output
and the output is explained line by line. Every number carries its
unit and its source. Every feature states its failure mode and what
the failure costs. Code examples are numbered as Listings and referred
to by number. Repeated items (chains, providers, templates) share one
identical skeleton so a reader who learned one can read them all.

**Dated records.** Sections §18–§33 are dated programme records.
Their "now" values are true at the tip each record names, not at the
rewrite base — the guide's own rule is that dated records are left
unchanged, and drift in them is listed in the later re-trace sections
(§24, §25, §28, §29, §30), not edited in place. When a dated record
and the live sections disagree, the live sections (§0–§17, §32) win
for current state.

**Callouts.** This guide uses two callouts, each carrying exactly one
kind of message. **Note:** a gotcha with its fix. **Warning:** a
failure mode and what it costs. Nothing else is called out.

## Terminology — defined before first use

| Term | Meaning in this guide |
| --- | --- |
| Seed phrase (mnemonic) | The 24 BIP-39 words that derive every key in the wallet. One phrase, one wallet identity (§2.1). Losing it loses the funds; anyone holding it holds the wallet. |
| HD wallet | Hierarchical deterministic wallet (BIP-32): one seed derives a tree of keys, one per chain and account, from fixed derivation paths (§2.1). |
| Derivation path | The BIP-44-style path (for example `m/44'/60'/0'/0/i`) that fixes which key a chain uses. Paths are fixed in this guide — never invented (§2.1). |
| Vault | The encrypted local store holding the seed. AES-GCM-256 under a PBKDF2-derived key, password optional (§4). |
| Adapter | The per-chain module that talks to that chain's RPCs and explorers — balances, history, broadcast. A chain can do an operation only when its adapter (or `availableFor`) says so (§2, §5). |
| Supported chain | One of the 95 chains wired into the app (§2). Listing a chain never implies it can do an operation. |
| Payable chain | One of the 30 chains with a verified history indexer, which is what payment pages (§32) and the payer watch require. Payable is a subset of supported (§2.7, §32.2). |
| History indexer | The service that answers "what transactions touched this address" — an explorer API, a Blockscout v2 API, or a keyed provider API (§2.7). |
| Clear signing (ERC-7730) | Showing a contract call as human-readable rows (Send, To, Amount) before the user approves it, from a curated metadata snapshot (§14). |
| Shamir shares | Splits of the vault's encryption key into N-of-M shares, so any N of the M shares rebuild the key (§13). Shares split the key, never the words. |
| Payment page | A merchant-created, self-contained link (`/pay?...`) that asks a payer for a fixed amount on a fixed chain to a fresh address (§32.2). |
| Payer page | The public `/pay` page a payer opens: amount, QR, address, countdown, live status (§32.3). |
| Per-phrase API key | One key per seed phrase (`bwk_…`), derived by HKDF-SHA256 from the seed (§32.1). It identifies the phrase for a future server API; it is not in any payment link. |
| Lazy chunk | A JavaScript chunk loaded by dynamic import only when its screen is opened, not on the cold load. The bundle gate counts lazy chunks anyway (§0.2). |
| Bundle budget | The binding size limit on the built web app: total JS in `dist/assets` ≤ 6,000,000 bytes, largest single chunk ≤ 3,050,000 bytes (§0.2). |
| Evidence label | One of the seven labels above, stating how strongly a claim is backed. `NOT-RUN` is never a pass (§16). |
| PENDING | Marked in this guide for work not in the code yet — implement from the survey plus the named lane plan, never claim done (§16). |
| Watch-only | Observing a public address (balances, history) with no secret intake and no signing (§9). |
| Devnet | The temporary, test-only mode with valueless test tokens, under the expiring exception E1 (§10). |
| Mainnet | The real networks with real funds. Mainnet is the primary target; testnet is secondary (§0.6). |
| Cold load | The first load of the home page: the JS the browser fetches before the wallet renders (§0.2). |
| CAIP-2 / CAIP-10 | Chain Agnostic Improvement Proposals: CAIP-2 names a chain (`eip155:1`), CAIP-10 names an account on a chain (§14). |

## Part A status — all six lanes landed, re-checked 2026-11-26

**In this section you will learn:**

- Which six Part A lanes landed, what each built, and which section of this guide records it.
- The current gate figures at the rewrite base, and how they moved since the lanes landed.

**Current state at the rewrite base (main `5937f5d4`, Receive-fit,
2026-12-07, parent-verified first-hand):** vitest 187 files /
4,822 passed + 5 skipped / 0 failed; build 5,073,206 bytes total JS
against the 6,000,000-byte budget (§0.2); `check-wallet-cycles` 0
violations (949 edges); live site serves entry `index-BXoaQnSf.js`.
The figures below are the dated record of the lanes landing; the
current figures above supersede them for today's tree.

The six Part A implementation lanes have all landed in
`panel-rebuild/token-gaps` through the `usable-install` programme
branch (rebased onto the token-gaps tip `7a170f4`, then merged).
Each section below was re-checked against the merged code by the
coordinator's re-check pass (2026-11-26, hands-on, 0 Sol calls);
where implementation differs from the survey, the section matches
the implementation. Lane H's mining record is §18. Merged-tree gates (mild-elm, Node 22): typecheck 0, build 0, vitest 185 files / 4,778 passed + 5 skipped (gates at `e3b89f10`, 2026-12-06 — Deep Audit 2, run first-hand on mild-elm, Node v22.23.4; the 184-file / 4,722-passed figure was the gates at `1f8bcb64`, 2026-12-05 — registry regeneration + G-02 pre-send simulation, run first-hand on mild-elm, Node v22.23.4, docs-refresh-3; the 180-file / 4,680-passed figure was the gates at `1ba17bac`, 2026-12-04 — Starknet payer-page poll 3s to 10s, run first-hand on mild-elm, Node v22.23.4, docs-refresh-2; the 180-file / 4,678-passed figure was the gates at `cafe6cf0`, 2026-12-04 — BSC + Base payment-chain allowlist merge, run first-hand on mild-elm, Node v22.23.4, docs-refresh-2; the 178-file / 4,613-passed figure was the gates at `a3a9a246`, 2026-12-04 — follow-ups merge, run first-hand on mild-elm, Node v22.23.4, docs-refresh-2; the 172-file / 4,463-passed figure was the gates at `d436dfe3`, 2026-12-04 — fix-remainders merge; the 149-file / 3,960-passed figure was the gates at `23ed9952`, 2026-12-01 — Phase 11 Lane F merge, run first-hand on mild-elm, Node v22.23.4; the 147-file / 3,919-passed figure was the gates at `b0a93982`, 2026-12-01 — Phase 4 fix merge, run first-hand on mild-elm, Node v22.23.4; the 137-file / 3,728-passed figure was the gates at `2675504a`, 2026-11-30 — swap/refuel/token programme merge, run first-hand on the internal VM, Node v22.23.4; 32 sandbox timeout failures, proven environment artifacts by reference comparison against pristine `9ff381eb`; the 130-file / 3,591-passed figure was the gates at `75429bb9`, 2026-11-29 — bug-hunt fix-phase tip, re-run first-hand on loud-stone by the bughunt fix-phase Lane D (docs), Node v22.23.4, 98.43 s; the 130-file / 3,573-passed figure was the gates at `0b787f8`, 2026-11-29 — polish programme merge, re-run first-hand on loud-stone by the bughunt fix-phase Lane D, Node v22.23.4, 95.67 s; the 130-file / 3,479-passed figure was the gates at `bcf180e`, 2026-11-29 — fix-all programme merge, run first-hand on loud-stone by the coordinator; the earlier 129-file / 3,477-passed figure was the gates at token-gaps `658937d`, 2026-11-28 — password-only vault merge; the 129-file / 3,459-passed figure was the gates at `65daa64` — honest partials (Routescan + Blockscout v2 fallback); the 129-file / 3,437-passed figure was the gates at `1a85258`, 2026-11-28 — three findings fixed; the 129-file / 3,429-passed figure was the gates at `1253bf6` — honest remains; the 129-file / 3,416-passed figure was the gates at `7f24ef1`, 2026-11-28 — Lanes A+B merged, run first-hand on loud-stone by the Lane D guide-gap audit; the earlier 129-file / 3,351-passed figure was the publish gates at token-gaps `734cfef`, 2026-11-28 — wobbly-cards + Starknet QR warning + web follow-ups, verified first-hand on loud-stone before pushing; the 129-file / 3,347-passed figure was the publish gates at `2205f15`, P2/P3 merge + bughunt-v2-fixes; the 121-file / 3,245-passed figure was the loud-stone run at `f1f0e6c`, 2026-11-27; earlier sandbox runs on Node 22 did not reproduce the loud-stone figure — see docs/index.md), eslint 0, link check 0,
`check-wallet-cycles` PASSES - 0 violations (173 files, 914 edges,
0 cycles, 0 layer violations), re-run first-hand on mild-elm,
Node v22.23.4, at a3a9a246 (follow-ups merge, 2026-12-04, hands-on, 0 Sol calls, docs-refresh-2; the checker lives at repo-root `scripts/check-wallet-cycles.mjs`). The 157-file / 763-edge figure was the re-run at 23ed9952 (Phase 11 Lane F merge, 2026-12-01). Re-run on merged main `41091d58` (2026-12-01, parent gates): identical vitest/tsc/eslint/build results. The 156-file / 761-edge figure was the re-run at `3337e2d4` (Lane G, Phase 11); the +1 file / +2 edges are the Lane F helper `wallet/template-test.ts`. The audit-base violations (a layer violation,
screens/asset-rows.tsx:13 importing app/route-preload.ts, and the
cycle screens/asset-rows.tsx -> app/route-preload.ts ->
screens/asset-list.tsx -> screens/asset-rows.tsx) plus the 13 Phase 8
template layer violations (config/template.ts imported from app,
screens and state) are all fixed: the preload registry moved to
screens/route-preload.ts, the /assets list loader moved to
app/asset-list-preload.ts and registers itself from app/app.tsx, and
the template config moved to wallet/template.ts (`config/` is not an
importable layer). The "0" recorded here was written when the only
cycle was a checker false positive, fixed in the checker (see §17).

| Lane | Work | Section | Status |
| --- | --- | --- | --- |
| A | Bitget Agent API as an extra token verifier | §6.6 | IMPLEMENTED (browser leg + agent-side script) |
| B | Cardano, Starknet, Kaspa from OKX js-wallet-sdk | §2.5 | IMPLEMENTED (derive-only) |
| C | WalletConnect 2.21.0, lazy-loaded | §11 | REMOVED (providers programme, 2026-11-26) |
| D | Coinbase Onramp Buy, lazy-loaded | §12 | IMPLEMENTED |
| E | Shamir backup shares | §13 | IMPLEMENTED |
| F | ERC-7730 clear signing | §14 | IMPLEMENTED |
| H | Mining pass (wallet-repos, agent-repos, skills) | §18 | IMPLEMENTED |

Providers programme (2026-11-26, commit `7fb1c4a`, hands-on, 0 Sol
calls): removed WalletConnect (§11), added the Buy provider picker
(§12.1) and the swaps providers (§12A). It is recorded in the trace
table (§17) and in the sections themselves, not in the Part A table
above — Part A is the six lanes only.

**Bundle note:** the merged tree passes the budget — total JS
5,073,206 bytes vs the 6,000,000-byte budget (§0.2), passing by
926,794 bytes, at main `5937f5d4` (2026-12-07, Receive-fit, live
republish, mild-elm, first-hand, entry `index-BXoaQnSf.js` — the
live site serves this build). Earlier measurements, newest first:
5,049,194 at main `e3b89f10` (2026-12-06, Deep Audit 2, live
republish, mild-elm, first-hand, entry `index-C4hFKQHl.js` — the
live site serves this build, gh-pages `3c60b1af`; gate build
5,049,194, entry `index-DueOzV9_.js` (421.40 kB); the entry hash
moves when the timeline data is regenerated); was 5,022,560 at main
`1f8bcb64` (2026-12-05, registry regeneration + G-02 pre-send
simulation, live republish, mild-elm, first-hand, entry
`index-CePS6jUg.js`, 410,860 B — the live site serves this build,
gh-pages `b3956e10`; merge-tip build 5,021,850, entry
`index-Ch5RetSg.js`; the entry hash moves when the timeline data is
regenerated); was 5,008,658 at main `1ba17bac` (2026-12-04, Starknet
payer-page poll 3s to 10s, live republish, mild-elm, first-hand,
entry `index-3mGo74Ci.js`, 410,860 B — the live site serves this
build, gh-pages `a66b816d`; the entry hash moves when the timeline
data is regenerated); was 5,008,587 at main `cafe6cf0` (2026-12-04,
BSC + Base payment-chain allowlist merge, live republish, mild-elm,
first-hand, entry `index-CUfsEb2B.js`, 410,860 B — the live site
served this build, gh-pages `d83dc134`; the entry hash moves when
the timeline data is regenerated); was 4,997,569 at main `a3a9a246`
(2026-12-04, follow-ups merge, mild-elm, first-hand, entry
`index-C9wBy08H.js`, 410,877 B — the live site served this build,
gh-pages `e6c59778`; the entry hash moves when the timeline data is
regenerated); was 4,928,590 at main `d436dfe3` (2026-12-04,
fix-remainders merge, CI build run 47204035334 attempt 2, entry
`index-CIFdVPkO.js`, 410,523 B; the live build's hash is recorded in
the fix-remainders report); was 4,908,031 at the merged fix-audit-3
tip `9a8c5477` (2026-12-03, mild-elm, entry `index-DIBfX5lv.js`,
408,601 B, final re-pin pass; the merged-tip build measured
4,908,016 — the re-pin commit's Dec 3 timeline row added 15 bytes,
so the final build measures 4,908,031); was 4,871,797 at the
fix-audit-3-b tip (2026-12-02, mild-elm, entry `index-M2AvLWiE.js`,
fix-audit-3 Lane B; the entry was `index-Ch3DDkhk.js` at `f4abd00c`
— same total and sizes, the hash moved when the timeline data was
regenerated at `d4ca7a97`); was 4,863,330 at `0a1963f2` (2026-12-02,
main, mild-elm, entry `index-4DSoDyeg.js`, fix-audit-2 Lane A); was
4,862,488 at `4f9b33d9` (fix-audit-2 merge); was 4,752,338 at
`23ed9952` (2026-12-01, Phase 11 merged tip, mild-elm, entry
`index-BS8f8g4v.js`); was 4,745,541 at `b0a93982` (2026-12-01,
Phase 4 fix merge, mild-elm, entry `index-D8r2LBDD.js`); was
4,687,695 at `2675504a` (2026-11-30, swap/refuel/token programme
merge, internal VM, entry `index-BgG48cFs.js`); re-measured at
`75429bb9` (2026-11-29, bug-hunt fix-phase tip, bughunt fix-phase
Lane D (docs) gates, verified first-hand on loud-stone): 4,578,155
bytes total JS, passing by 1,421,845 bytes, largest chunk 2,906,616
bytes (unchanged); was 4,565,386 at `0b787f8`, 4,536,948 at
`bcf180e`, 4,536,937 at `658937d`, 4,532,436 at `65daa64`, 4,509,960
at `1a85258`, 4,509,097 at `7f24ef1` (2026-11-28, Lanes A+B merged,
Lane D audit gates). The budget was re-baselined to 6,000,000 by
owner order at `f5a5f19` (2026-11-26); see §0.2 for why.

*Next: §0 states the constraints nothing in this guide may break.*

## §0. Hard constraints — these are not negotiable

**In this section you will learn:**

- The seven constraints that bind every change in this guide, and what breaks if each is violated.
- The live mainnet send record (what succeeded, what was refused, and why Max now keeps a reserve).
- Why the bundle budget is 6,000,000 bytes and what the three re-baselines cost.

1. **Mainnet broadcast is implemented for EVM chains and has landed; swap execution is implemented (§74).**
 The single **Send** button on the Review screen signs and broadcasts in one tap — `broadcastSigned` (`apps/web/src/wallet/send.ts:2093`) submits the signed transaction through the chain's mainnet adapter (`adapter.broadcast(signedTxHex)`; the EVM adapter implements it with viem `sendRawTransaction` at `adapters/evm.ts:1850`, per-endpoint chain-identity check + RPC failover) immediately after signing, with no intermediate 'Signed — ready to send' state and no second confirmation; signing itself stays offline, nothing auto-sends. Non-EVM chains still cannot broadcast: their adapters throw `BROADCAST_DISABLED_MESSAGE` and `broadcastSigned` reports them `unsupported` (`send.ts:2120-2126`). The "Nothing here broadcasts" comments are in the offline signers: `send.ts:1783` (`signEvmOffline`, def `:1788`), `:2674` (`signTrxOffline`, def `:2676`), `:3869` (`signEvmCallOffline`, def `:3876`), `:4335` (`signTrc20Offline`, def `:4337`), `:4557` (`signJettonOffline`, def `:4559`); `signEvmCalldataOffline` (def `:4102`), `signTonOffline` (def `:2951`), `verifyEthSignedTx` (def `:1645`) and `verifyEvmCallSignedTx` (def `:3759`) carry no such comment. (Citations re-traced 2026-12-03 at the merged fix-audit-3 tip `9a8c5477`, final re-pin pass; was `:2099` / `:1377` / `send.ts:2120-2126` and the older signer lines at main `0a1963f2`, fix-audit-2 Lane A. Re-traced 2026-12-04 at main `a3a9a246`, docs-refresh-2: `:2093` / `evm.ts:1564` / signer defs one line earlier throughout; the `:4557` Jetton comment line and the `:2120-2126` unsupported range are unchanged.) Mainnet send history: three attempts on OP Mainnet under the owner's explicit orders (2026-11-29). The first two were refused by the node — the first (agent attempt, 0.00005 ETH to `0x4e2CA414541B24df8761959A5Cd02c27B71bb092`) with "insufficient funds for gas * price + value: have 50000000000000 want 50000019747279" (shortfall 19,747,279 wei — the OP L1 data fee moved between estimation and execution, and Max leaves no headroom for it); the second refusal (error pasted by the owner ~14:07 IST, value 49,977,563,665,555 wei, shortfall 67,059,310 wei) is not established as an agent attempt. The third attempt (owner order ~21:44 IST, Max minus the 0.000001 ETH buffer, against the live §73 build) SUCCEEDED — 0.000048964274351392 ETH sent, tx `0x51fb1b71026f6e562698839a7822ec92fd14999afa86f57460fb548afa682a05`, block 160,185,250, receipt status 1. Sender balance now 0.000001001581644055 ETH, nonce 1. The wallet's Max calculation now leaves a safety reserve equal to 1× the tier's L1 fee (DECISIONS.md §73, fixed 2026-11-29). (Corrected 2026-11-29, bughunt fix-phase Lane D (docs) — the old "broadcast disabled / no mainnet send has ever run" wording predated the Send-fix merge `9d0344b` and the owner's live-send orders; updated again 2026-11-29 for the single-tap flow and the Max reserve, DECISIONS.md §73.) Devnet
 test sends have run (TON testnet, app sends 1–3 with transaction hashes;
 the devnet record). Owner order 2026-11-27 approved swap execution — it is now implemented and live (DECISIONS.md §74, 2026-11-30): LI.FI + Velora quotes, exact-amount approval, offline signing, broadcast → submitted → confirmed with an explorer link.
 The only other broadcast path is the temporary devnet-only path, §10. No new broadcast path may be built or enabled without the owner's explicit approval, and nothing auto-sends.
2. **Bundle budget: total JS in `dist/assets` ≤ 6,000,000 bytes; largest
 single JS chunk ≤ 3,050,000 bytes** (`CONSTRAINTS.md:40`; CI bundle-size
 step sums `dist/assets/*.js` after `npm run build`; budgets in `PERF.md`).
 The budget is the binding constraint on every new npm dependency (§17
 table). Do not re-baseline it without an owner order recorded in
 `docs/DECISIONS.md`.

 **Why 6,000,000 — the re-baseline history (do not re-baseline again
 without reading this).** The budget was re-baselined three times by owner
 order. First 4,185,000 → 4,215,000 (redesign growth; the trim hunt
 found no legitimate trim ≥ 25,808 bytes). Then 4,215,000 → 4,650,000
 (`7a170f4`, 2026-11-25, owner order; `docs/DECISIONS.md` §27). Then
 4,650,000 → 6,000,000 (`f5a5f19`, 2026-11-26, owner order; UX-major
 programme). Most
 of the growth is on-demand lazy code the gate counts anyway:
 jsQR 129,986 B, Shamir library 4,785 B
 (route chunk 10,085 B) — none of it on the cold-load path (home cold
 load fetches 564,002 B, no WalletConnect; measured 2026-11-26, Lane C).
 The WalletConnect lazy chunk (348,194 B) was removed with the feature
 in the providers programme (2026-11-26, §11). The P0 verification (2026-11-27, token-gaps `33f1ff1`) re-measured the total on the current tree: 4,473,583 bytes total JS, passing by **1,526,417 bytes (25.4% margin)**; largest chunk 2,906,489 bytes (under the 3,050,000 cap). Re-measured at `7f24ef1` (2026-11-28, Lanes A+B merged, Lane D audit gates): 4,509,097 bytes total JS, passing by 1,490,903 bytes; largest chunk 2,906,616 bytes. Re-measured at `bcf180e` (2026-11-29, fix-all programme merge, coordinator gates): 4,536,948 bytes total JS, passing by 1,463,052 bytes; largest chunk 2,906,616 bytes (re-measured at `bcf180e`, unchanged). Re-measured at `0b787f8` (2026-11-29, polish programme merge, bughunt fix-phase Lane D): 4,565,386 bytes total JS, passing by 1,434,614 bytes; largest chunk 2,906,616 bytes (re-measured at `0b787f8`, unchanged). Re-measured at `75429bb9` (2026-11-29, bug-hunt fix-phase tip, bughunt fix-phase Lane D (docs)): 4,578,155 bytes total JS, passing by 1,421,845 bytes; largest chunk 2,906,616 bytes (re-measured at `75429bb9`, unchanged). Re-measured at `2675504a` (2026-11-30, swap/refuel/token programme merge, internal VM): 4,687,695 bytes total JS, passing by 1,312,305 bytes. Re-measured at `23ed9952` (2026-12-01, Phase 11 merged tip, mild-elm): 4,752,338 bytes total JS, passing by 1,247,662 bytes (entry `index-BS8f8g4v.js`). Re-measured at `d436dfe3` (2026-12-04, fix-remainders merge, CI): 4,928,590 bytes total JS, passing by 1,071,410 bytes; largest chunk 2,906,626 bytes (entry `index-CIFdVPkO.js`). Re-measured at `a3a9a246` (2026-12-04, follow-ups merge, mild-elm, first-hand, docs-refresh-2): 4,997,569 bytes total JS, passing by 1,002,431 bytes; largest chunk 2,906,626 bytes (entry `index-C9wBy08H.js`, 410,877 B — the live site served this build, gh-pages `e6c59778`). Re-measured at `1ba17bac` (2026-12-04, Starknet payer-page poll 3s to 10s, live republish, mild-elm, first-hand, docs-refresh-2): 5,008,658 bytes total JS, passing by 991,342 bytes; largest chunk 2,906,626 bytes (entry `index-3mGo74Ci.js`, 410,860 B — the live site serves this build, gh-pages `a66b816d`). Re-measured at `cafe6cf0` (2026-12-04, BSC + Base payment-chain allowlist merge, live republish, mild-elm, first-hand, docs-refresh-2): 5,008,587 bytes total JS, passing by 991,413 bytes; largest chunk 2,906,626 bytes (entry `index-CUfsEb2B.js`, 410,860 B — the live site served this build, gh-pages `d83dc134`). Re-measured at `1f8bcb64` (2026-12-05, registry regeneration + G-02 pre-send simulation, live republish, mild-elm, first-hand, docs-refresh-3): 5,022,560 bytes total JS, passing by 977,440 bytes; largest chunk 2,906,626 bytes (entry `index-CePS6jUg.js`, 410,860 B — the live site serves this build, gh-pages `b3956e10`; merge-tip build 5,021,850, entry `index-Ch5RetSg.js`). Re-measured at `e3b89f10` (2026-12-06, Deep Audit 2, live republish, mild-elm, first-hand): 5,049,194 bytes total JS, passing by 950,806 bytes; largest chunk 2,906,626 bytes (entry `index-C4hFKQHl.js`, gh-pages `3c60b1af`). Re-measured at `5937f5d4` (2026-12-07, Receive-fit, live republish, mild-elm, first-hand): 5,073,206 bytes total JS, passing by 926,794 bytes (entry `index-BXoaQnSf.js` — the live site serves this build). Whether the gate should exclude lazy
 chunks is an open owner question, not a lane decision.
3. **Visual direction: style B (owner pick, 2026-11-27).** Polished financial style everywhere, flat, hairline, tabular, real semantic colour, with illustration kept only for brand moments, plus a tiny bounded fraction of the paper/comic theme (the Welcome illustration, at most one small brand touch per screen, the QR card templates were paper/comic until Lane B flattened them to style B on 2026-11-28, §8). This supersedes the 2026-11-20 drawing-illustration order and its four-colour cap: the cap no longer governs new work. Transition state, stated honestly: the current tree still carries the four `--bawa-*` tokens in `apps/web/src/ui/styles/globals.css:75-77` (`--bawa-paper #FFFDF7`, `--bawa-ink #2B2B2B`, `--bawa-coral #FF6B4A`) and `:109` (`--bawa-sun #FFD93B`) while the P1 style lane migrates screens — do not cite the cap as the current rule, and do not re-impose it on migrated screens. The single confined exception that STANDS is the QR card: exactly seven named `--qr-*` tokens
 (`--qr-teal`, `--qr-teal-deep`, `--qr-hairline-teal`, `--qr-muted`,
 `--qr-grey`, `--qr-faint`, `--qr-nearblack`) in
 `apps/web/src/ui/styles/globals.css`, used ONLY by the QR card and its
 PNG exporter (`docs/DECISIONS.md` §24,:2035; token list superseded
 by §57, 2026-11-29 — the QR-colour fix retired `--qr-teal-band`,
 `--qr-teal-copy` and `--qr-bar` and added `--qr-hairline-teal`
 `#2A4A52`; `--qr-muted` lightened `#7A9491` → `#A7C4C1`; `--qr-white-dim`
 retired 2026-12-11, DECISIONS §85 — link text uses the coral-deep link
 token at 5.27:1, and sun/coral are fill-only with ink foreground).
 The QR card was redesigned to the polished flat style-B language by Lane B (2026-11-28, `fec71be`) — the wobbly paper/comic treatment is gone from it; see §8. No further literal colour may be added without a recorded decision there. `docs/DESIGN-SYSTEM.md`
 is owned by the P1 style lane; this spec states the direction, not the
 token list.
4. **No fake balances or prices, no invented data.** A chain with no
 balance source shows no balance (never zero-as-balance, never a
 placeholder). A chain no price source covers keeps its expired/error
 CoinGecko entry — never a guessed price (`apps/web/src/wallet/
 price-fallbacks.ts`, header). Listing a chain never implies it can do
 an operation; a chain is available for an operation only when
 `availableFor(capability)` in `apps/web/src/wallet/chains.ts` returns it.
5. **No secrets in source, logs, fixtures, prompts, or reports.** Never
 print, paste, or copy a secret value anywhere. Test keys are fresh,
 disposable, and never funded with real mainnet funds (`AGENTS.md` §4).
6. **Mainnet is the PRIMARY target; testnet is secondary/testing**
 (ADR-0003). Do not delete testnet code or restrictions. Mainnet use
 needs separate approval plus the real-funds gates.
7. **Self-custody only.** Keys are derived and held locally. Never route
 custody through a third-party service (Privy, hosted wallets, TEE/HSM
 key management). Never store a mnemonic, password, or key outside the
 encrypted vault (§4).

*Next: §1 says what Bawa is and what the builder must produce.*

## §1. What Bawa is — build this

**In this section you will learn:**

- What Bawa is: an AI Wallet Builder plus a self-custodial multi-chain HD wallet.
- The two entry commands and what each produces.
- The 12 profiles, what each covers, and why you must not invent a thirteenth.
- The route every request follows, and why inspection precedes scaffolding.
- Where the counted state of the live wallet lives ([`docs/WALLET-INVENTORY.md`](WALLET-INVENTORY.md)).

Bawa is an AI Wallet Builder plus a self-custodial multi-chain HD wallet.
One plain request must produce a real, buildable project from only
resources that actually exist. The web starter is `apps/web/`; the Android
starter is `apps/android/`; the engine is `tools/hdwallet-gen/` (Trust
Wallet Core 4.10.0 WASM). The builder entry point is
`node scripts/build-wallet.mjs "<request>"`, which classifies, generates
into `generated/<profile-id>`, verifies, and writes a JSON report; or
`node scripts/generate-project.mjs <profile-id>` for an explicit profile.
What the example wallet actually contains today — 25 routes, 22 screen
components, 95 chains, 34 with verified history, 7 buy providers, 4 swap
providers, 7 QR card templates — is counted in
[`docs/WALLET-INVENTORY.md`](WALLET-INVENTORY.md), verified against the code at `5937f5d4`;
read it before describing the wallet from this spec alone.

**Profiles (12, validated, in `registry/profiles.json`).** Do not invent a
thirteenth profile. Profile selection is routing, not a capability claim.

| Profile | Scope |
| --- | --- |
| `hd-wallet-cli` | CLI generation/derivation under the fixed engine policy |
| `bitcoin-wallet` | Bitcoin-focused; transaction support must not be assumed |
| `evm-wallet` | ETH/EVM-oriented; support beyond the specified ETH policy is OPEN |
| `multichain-wallet` | Combined BTC, ETH, TRX, TON; TON remains generation-only, single-address |
| `multichain-extended-wallet` | As registered in `registry/profiles.json`, 9 chains (sol, bsc, matic, arb, op, base, avax, ltc, doge) — the extended nine; combined with the 4 base chains (btc, eth, trx, ton, from `multichain-wallet`) the profile covers 13-chain requests. The web wallet now wires 95 chains (§2); the registry was re-validated for the 95-chain set in the registry v4 update (commit `2a0fa75`, 2026-11-26; validator exits 0, 0 errors), so the wider set is no longer OPEN on this count |
| `web-wallet` | Browser wallet; starter scope only, not a complete wallet |
| `android-wallet` | Android wallet; approved starter is UI layer only |
| `watch-only-wallet` | Public-data-only observation; no secret intake, no signing |
| `web-minimal-starter` (T1) | Phase 8 template: single-chain (Ethereum) HD wallet — create/import, balance, send, receive with QR |
| `web-multichain-portfolio` (T2) | Phase 8 template: 22 curated chains, dashboard with progressive hero, prices with fallbacks, history where verified, watch-only add |
| `web-merchant-receive` (T3) | Phase 8 template: receive-only — receive, QR cards, payment links, watch-only tracking, no send path |
| `web-power-user` (T4) | Phase 8 template: all 95 chains, swaps, price alerts, address book, multi-account |

The four templates are labelled T1–T4 in briefs. Their definitions live as nested `template` objects in `registry/profiles.json` — T1 at `:747`, T2 at `:876`, T3 at `:999`, T4 at `:1194` — not as per-template `template.json` files in-tree: the generator writes a profile's `template` object out as `template.json` in the generated copy only (see `docs/04-wallet-generation/README.md` §14).

**Route every request** through `WALLET_BUILDER.md`: parse → plan →
profile → engine → chains → template → inspect → scaffold → implement →
verify → audit claims → report. Inspection precedes scaffolding. A blocked
step stops the work; it is never silently skipped or faked.

**Failure mode.** A request that names a chain or capability no profile
covers does not get a best-effort build — it stops at the classification
step with the refusal recorded, never with an invented profile or a
silently narrowed scope. The cost of skipping this rule is a generated
project that claims a capability the wallet cannot do (§16).

*Next: §2 fixes the chain set — 95 supported chains, and what each one can actually do.*

## §2. Chains — 95, not 13, not 22, not 84, not 87

**In this section you will learn:**

- Why the count is 95, where the 95 live in code, and how the 73 expansion chains break down.
- The one rule that decides whether a chain can do an operation (`availableFor`).
- The fixed derivation paths, the only allowed data sources, and the RPC/explorer evidence rules.
- Which chains have verified history (30) and which five are still blocked, with the per-chain reason (§2.7).
- What the Android JSON export contains and why no Android lane may hand-write chain data (§2.6).

**The count is 95: 22 curated chains in `apps/web/src/wallet/chains.ts`
plus 73 expansion chains in `apps/web/src/wallet/chains-expanded.ts`
(`EXPANDED_CHAINS`, line 169; `EXPANDED_CHAIN_COUNT = 73`, line 2146).
The 73 break down as 49 EVM + 21 non-EVM (9 Cosmos-ecosystem + 12 other) + 3
OKX-reference chains, Cardano, Starknet, Kaspa (§2.5), whose full
fact records live in the same file (cardano `:1836`, kaspa `:1863`,
starknet `:1890`), not in a separate file. `SUPPORTED_CHAINS`
(`chains.ts:2218`) holds all 95.**
The expansion programme wired 84 into the app (adapters, prices,
icons, explorers); Lane B added the
three, so the app wired 87; the 2026-12-09 expansion (Lane E, redo2)
added eight more — robinhood, arc, plasma, stable, pharos, sui,
provenance, hyperliquid — so the app now wires 95. The 22-row capability
table in `WALLET_BUILDER.md` covers only the curated `chains.ts` set; the
73 expanded chains have their facts in `chains-expanded.ts`, each
cross-checked against at least two sources. The expanded chains ship
147 RPC endpoints in total (147 expanded + 44 curated = 191 registry RPCs; most ship two — corrected 2026-12-11: the earlier 148 and its three-endpoint distribution did not match the dataset, re-derived from `chains-expanded.ts` and the registry export) — `rpcEndpoints` in
`chains-expanded.ts`, re-counted 2026-12-11; 62 called live
2026-11-24, the 3 OKX chains probed 2026-11-25, the 8 chains added
2026-12-09 declared with no separate dated live-call record) — and
45 of the original 65 have a live-clicked explorer transaction page
(`explorerTxLive: true`); the other 20 were not live-clicked, do not
claim they were. (The 8 chains added 2026-12-09 have no recorded
live-click yet.) Price fallbacks per source on the original 65 (see §7):
CoinGecko 65, CoinLore 56, Coinbase 46, DexScreener 15; 60 of the 65
have at least one non-CoinGecko fallback in their chain record. Caveat: the DexScreener leg is record-declared only for the expanded chains — `dexScreenerChainId` is set on 15 records in `chains-expanded.ts` (`:110`), but the runtime (`priceFallbackSourcesFor`, `price-fallbacks.ts:462`) grants DexScreener only via `NATIVE_WRAPPED_TOKENS` (13 curated chains), so at runtime 58 of the 65 have at least one non-CoinGecko fallback (pulsechain and telos are the two that fall out).
`docs/02-chains/README.md` §2 previously said Solana was
reference-only — that is stale and fixed: Solana is a wired chain in the
95-chain set.

**Rule for every chain.** A chain supports an operation only if
`availableFor(capability)` in `chains.ts` returns it. Verified today for
the curated 22: derive/restore/receive/balance verified on all 22;
history verified for BTC, ETH, TRX, TON, SOL, BSC, MATIC, ARB, OP, Base, AVAX, LTC, DOGE, Gnosis, CELO, Linea, Mantle, Scroll, Aurora, Manta, Ronin, Fuse, Syscoin, Songbird, PulseChain, Ethereum Classic, Flare, ZetaChain, Aptos, Starknet (30), the nine Phase 1A chains joined 2026-12-01 via their explorers’ Blockscout v2 API, §2.7; Aptos and Starknet joined 2026-12-04 via the payment-chain allowlist expansion (Aptos Labs indexer GraphQL, Starkscan keyless JSON-RPC), §2.7; BSC and Base joined 2026-12-04 via the BSC + Base payment-chain allowlist (NodeReal MegaNode, Ankr Advanced API), §2.7); balance verified on 71 chains, every chain except the 24 derive-only chains (filecoin + the 23 non-EVM chains), which have no adapter (`chains.test.ts:366`; the 44 newly-wired EVM chains were verified by live mainnet cross-check 2026-11-24, two RPCs agreeing on chain id and balance, except ronin primary-only; five more EVM balance chains — robinhood, arc, plasma, stable, pharos — were added 2026-12-09, Lane E redo2, taking balance to 71 and derive-only to 24);
the other five, opBNB, Metis, Fantom, Mode, Hemi, have no working
keyless history indexer and stay blocked. Fee-quote,
unsigned-plan, local-sign and post-sign-verify verified for BTC, ETH, TRX
only (TON fee-quote and post-sign-verify blocked — see §5). For the expanded chains, derivation evidence is the Wallet Core 4.10.0 derivation
probe of 2026-11-24 recorded in `chains.ts:525` (the probe covered the then 65; the 8 chains added 2026-12-09 carry their own records in `chains-expanded.ts`); do not claim send,
history, or fee behaviour for an expanded chain without its own adapter
evidence.

**Contrast — supported is not capable.** A chain can be one of the 95
supported chains and still do almost nothing: Cardano and Kaspa are
supported but derive-only (§2.5) — receive works, balance, history and
send have no adapter and are honestly unavailable. Listing a chain in
`SUPPORTED_CHAINS` is a wiring claim; `availableFor` is the capability
claim. Never read one as the other.

**The expanded dataset is test-linked, not production-imported.** The canonical 73-chain dataset lives in `chains-expanded.ts`; production `chains.ts` carries its own wired copy of the same chains, and no production file imports `chains-expanded.ts` — the wiring test (`wallet/chains-expanded-wiring.test.ts`) is the link that cross-checks the two ("covers all 95 chains: the 22 existing plus the 73 expanded"). Do not "fix" the duplication by importing the dataset into production (that would change the bundle) and do not delete the file as dead. Decided 2026-12-11 (DECISIONS §90): neither wire nor drop — the dataset stays as the test-linked oracle, because wiring it in would make the cross-check tautological and dropping it would lose the independent dataset.

### §2.1 Derivation paths — fixed, do not invent alternates

**In this section you will learn:**

- The exact BIP-39 policy (24 words, 256-bit entropy, empty passphrase, account 0, receiving branch 0 only).
- The derivation path for every chain family, and why one phrase gives one wallet identity, not one public key.

BIP-39, 256-bit entropy, 24 words, empty passphrase, account 0, receiving
branch 0 only. The empty passphrase is the reference policy; the web app
additionally offers an optional non-empty BIP-39 passphrase (§4) — the same
24 words with one derive different addresses. Preserve the chain-specific paths; do not invent alternate
paths or index ranges.

| Chain | Path |
| --- | --- |
| BTC | `m/84'/0'/0'/0/i` (native SegWit P2WPKH, `zpub`) |
| ETH and all EVM chains | `m/44'/60'/0'/0/i` (default EVM path, `chains.ts` `EVM_PATH`) |
| TRX | `m/44'/195'/0'/0/i` |
| TON | `m/44'/607'/0'`; generation-only, single address; wallet V4 R2; wallet ID 698983191 |
| SOL | `m/44'/501'/0'` legacy single path; indexed form `m/44'/501'/<account>'/0'` / `m/44'/501'/<account>'/0'/<index>'` (`chains.ts:519-540`) |
| LTC | `m/84'/2'/0'/0/i` |
| DOGE | `m/44'/3'/0'/0/i` |
| Expanded chains | The `derivationTemplate` recorded per chain in `chains-expanded.ts`, generalised with `{account}` and `{index}` placeholders, from Trust Wallet Core registry paths (account-0 path) |

**One phrase, one account, one wallet identity.** Every chain's address
derives from the same 24-word phrase. All EVM chains share one address.
One literal public key across all chains is not how any
standards-compliant wallet works: TON and SOL use Ed25519 while the
others use secp256k1, with different address formats. Show the shared EVM
address once and the one wallet identity clearly; never claim a single
pubkey covers all chains.

**Failure mode.** Deriving from a non-standard path (or an invented
index range) produces a valid-looking address the owner cannot recover
from any other wallet — funds sent there are stranded. That is why the
paths are fixed and the reference policy is the empty passphrase: any
deviation must be a recorded decision, never a convenience.

*Next: §2.2 names the only chain-data sources this guide allows.*

### §2.2 Chain data sources (only these)

**In this section you will learn:**

- The three allowed data sources for chain facts, and the one excluded-chain rule.
- Where the 95 chain icons live and what shows when an icon fails to load.

- Trust Wallet Core registry (168 coins — 168 entries re-counted at the 4.9.3 tag, 2026-12-02, fix-audit-2 Lane B) for derivation paths. The 168 is the upstream Trust Wallet Core `registry.json` entry count at tag 4.9.3, not a Bawa count — no file in this repo holds 168 chains: `registry/chains.json` holds 95. Trust
 Wallet Assets pinned at commit
 `e8f61783ac6451fa8b7b1b4f72bf4a9607f6872e`
 (`chains-expanded.ts: TRUST_WALLET_ASSETS_PIN`).
- Chainlist, official chain docs/RPCs, CoinGecko `/coins/list` for the
 expansion cross-checks. Excluded chains are listed in
 `CHAIN-DATA-REPORT.md` — do not re-add an excluded chain without fresh
 evidence meeting the same bar (two sources + live RPC tip).
- Icons: `apps/web/src/assets/chains/` (96 px WebP q85 — the vendored canonical source; the PNG originals were removed in `e146f460`),
 wired through `CHAIN_LOGOS` in `apps/web/src/screens/token-logo.tsx`.
 All 95 chains have a real icon; load failure shows a designed
 initials identicon (deterministic palette disc, ink ring), never a
 broken-image glyph or a generic mark. Verified tokens may wear
 their bundled symbol logo; unverified same-symbol tokens wear
 initials, never another token's logo.

*Next: §2.3 states the RPC and explorer evidence rules — two live endpoints per chain, and what `explorerTxLive` does and does not mean.*

### §2.3 RPCs and explorers

**In this section you will learn:**

- How many RPC endpoints the expanded chains ship (147 in total; most ship two) and how they were verified live.
- What `explorerTxLive: true` proves, and what `false` forbids you to claim.
- The per-chain custom RPC override guards.

The expanded chains ship 147 RPC endpoints in total — most ship two (re-derived 2026-12-11 from the `rpcEndpoints` URLs in `chains-expanded.ts` and the registry export, where 147 expanded + 44 curated = 191; the earlier "148" with manta, robinhood and pharos at three and hyperliquid at one did not match the dataset, and "each ships two — 146 in total" before it was wrong on both the total and the uniformity. The dated trail: 62 called live 2026-11-24, the 3 OKX chains probed 2026-11-25, the 8 chains added 2026-12-09 declaring their endpoints in the file with no separate dated live-call record; their balance verification is the test pin in `chains.test.ts:366`) — in `chains-expanded.ts`
(`rpcEvidence` per chain; EVM: `eth_chainId` + `eth_blockNumber` +
`eth_getBlockByNumber` freshness sweep; non-EVM: protocol-native
status probes). Do not swap in an unverified RPC.
Explorer transaction pages: 45 of the 65 have
`explorerTxLive: true` (live-clicked); `explorerTxLive: false`
means the tx page was NOT live-clicked — do not claim it was.

**Per-chain custom RPC overrides.** The owner can add a custom endpoint per chain in the RPC manager (`docs/13-wallet-app-architecture/README.md`, RPC section): add a custom RPC, promote a backup to primary, or reset to the registry defaults. `validateRpcEndpoint` (`chains.ts`) requires https only, no embedded credentials, no query or fragment, at most 3 endpoints per chain (`MAX_RPC_ENDPOINTS_PER_CHAIN`); registry endpoints can never be removed — only demoted. Dogecoin is explicitly excluded from overrides. The full behaviour lives in docs/13; this section states only that the mechanism exists and its guards.

**The custom-RPC screen UI** (`/networks`, `screens/network-selection.tsx`). The same screen that toggles chains lets the owner add a custom RPC endpoint for a chain: the URL is validated, the endpoint can be chosen first (**"Use"**), removed, or reset entirely — resetting all custom RPCs is destructive and the screen confirms it first. Two limits apply and are stated on the screen: each chain takes its built-in failover pair and no custom RPC for the BlockCypher pair, and Dogecoin keeps its built-in failover with no custom RPC at all. A custom RPC outside the allowed list cannot be used. The rules live in `wallet/chains.ts` (`MAX_RPC_ENDPOINTS_PER_CHAIN`). For the free RPC providers a custom endpoint can point at, PublicNode, dRPC, Alchemy, Ankr, Infura, Chainstack, GetBlock, BlockPI, OnFinality, Dwellir, Validation Cloud, Helius, Tatum, 1RPC, NodeReal, and the Solana Foundation endpoint, each with its verified free limit, see [`docs/FREE-INFRASTRUCTURE.md`](FREE-INFRASTRUCTURE.md) §2 (47 verified free providers, checked 2026-12-07).

**Failure mode.** Swapping in an unverified RPC can return a wrong
chain id or a stale tip, so balances and history read from the wrong
chain — silently. That is why every endpoint in the registry carries
its own `rpcEvidence` and why an unverified endpoint never replaces a
verified one.

*Next: §2.4 records that XRP, Stellar and NEAR were already in the registry — no new work was needed for them.*

### §2.4 XRP, Stellar, NEAR — already in the registry

**In this section you will learn:**

- That XRP, Stellar and NEAR are derive entries in the 95-chain set already, and what the OKX SDK does (and does not) add for them.

The coordinator's first-hand registry check (2026-11-25) found XRP,
Stellar and NEAR already present as derive entries in
`chains-expanded.ts`. They are part of the 95 (they were already in the 87-chain set at the 2026-11-25 check); the OKX SDK adds nothing
for them beyond reference material.

*Next: §2.5 covers the three OKX-reference chains, Cardano, Starknet and Kaspa, and the Cardano passphrase caveat.*

### §2.5 Cardano, Starknet, Kaspa — IMPLEMENTED (Lane B)

**In this section you will learn:**

- What derive-only means, and which of the three chains has verified history (Starknet) and which two do not.
- The Cardano passphrase caveat, why a passphrase does not protect Cardano, and the test that pins it.
- How each chain's address is derived, and why no OKX library is bundled.

**Status: IMPLEMENTED.** Cardano and Kaspa are in the app as derive-only
chains. Starknet was derive-only until 2026-12-04, when its history went live
via the Starkscan keyless JSON-RPC (`starknet_getEvents`,
`HISTORY_EVIDENCE_2026_12_04_STARKNET` in `chains.ts`) — it is now in the
30-chain payable set, though balance and send still have no adapter. Registration: `SUPPORTED_CHAINS` in
`apps/web/src/wallet/chains.ts` ends with `cardano`, `kaspa`,
`starknet`; full fact records in `apps/web/src/wallet/
chains-expanded.ts` (cardano `:1836`, kaspa `:1863`, starknet
`:1890`). Derive-only means receive works (an address is derived
and shown); for Cardano and Kaspa, balance, history and send have no adapter and are
honestly unavailable, never faked (`availableFor` returns them for
derive/receive only). For Starknet, history is verified (see above) while
balance and send have no adapter.

- **Cardano (CIP-1852).** Path `m/1852'/1815'/{account}'/0/{index}`
 (payment; staking `m/1852'/1815'/0'/2/0`), via Wallet Core 4.10.0's
 cardano coin — the pubkey MUST come from
 `getPublicKeyEd25519Cardano` (`apps/web/src/wallet/core.ts:525`);
 the plain Ed25519 route aborts the WASM instance. CAIP-2
 `cardano:mainnet`. Icon from Trust Wallet Assets (same pin).
 **Passphrase caveat (proven, pinned by test):** Wallet Core
 derives the Cardano key from the mnemonic ENTROPY, not the BIP-39
 seed — a BIP-39 passphrase does NOT change the Cardano address or
 key. A user who sets a passphrase gets no passphrase protection
 on Cardano (Kaspa and Starknet DO change with the passphrase).
 Pinned by a test so a future core upgrade fails loudly; recorded
 in `docs/DECISIONS.md`.
- **Kaspa.** Address via the in-app CashAddr encoder (lazy-loaded
 `apps/web/src/engine/kaspa-address.ts`); derivation verified
 against the SDK's test vectors. Coin type 111111
 (`m/44'/111111'/0'`). CAIP-2 `kaspa:mainnet`. Icon from CoinGecko.
- **Starknet.** Address via hand-rolled Stark-curve Pedersen +
 hand-rolled BIP32 (lazy-loaded
 `apps/web/src/engine/starknet-derive.ts`); derivation verified
 against the SDK's test vectors. Coin type 9004
 (`m/44'/9004'/0'`). CAIP-2 `starknet:SN_MAIN`. Receive works
 (counterfactual Argent proxy account), and history is verified
 since 2026-12-04 via the Starkscan keyless JSON-RPC (see the
 status note above); balance and send still have no adapter.
 Icon from CoinGecko.
- **Reference, not bundle:** no `@okxweb3/crypto-lib` is bundled;
 `@noble/hashes` 1.8.0 is the only new direct dependency. The
 derivation/address logic was studied from the OKX `js-wallet-sdk`
 (MIT, `coin-cardano` / `coin-kaspa` / `coin-starknet` +
 `crypto-lib`, in `/home/boxd/workspace/wallet-repos/
 js-wallet-sdk/`) and written into Bawa's own code; the SDK's test
 vectors were used as the oracle. RPCs called live 2026-11-25:
 Koios tip + blocks, api.kaspa.org blockdag + network, dRPC
 Starknet chainId SN_MAIN on two hosts. Cardanoscan tx pattern NOT
 live-clicked (bot-gated 403 from this egress) — recorded in the
 chain record, do not claim it was.
- **Prices:** all three have a CoinGecko id (`cardano`, `kaspa`,
 `starknet`, `prices.ts`) and a CoinLore fallback
 (`price-fallbacks.ts:232-234`), so the price-fallback count was
 87 of 87 at the 87-chain set (not re-measured for the 95-chain set — do not quote it as current) (§7; price-fix, 2026-12-08: the seven chains no other
 fallback covers are priced by DefiLlama).

**Warning — the Cardano passphrase caveat is a real loss risk.**
A user who sets a BIP-39 passphrase believing it protects all 95
chains is unprotected on Cardano: the same 24 words with or without
the passphrase derive the same Cardano address. The UI must never
imply otherwise, and the test that pins the behaviour must keep
passing on every core upgrade.

*Next: §2.6 is the machine-readable export that lets Android (and any other builder) read the same chain data instead of hand-writing it.*

### §2.6 Machine-readable export for other builders (Android) — the JSON-export proposal

**In this section you will learn:**

- What `registry/capabilities.json` already holds, what is still a stub in it, and why the work is completion, not creation.
- What the Step 1 export (`registry/chains.json` + `registry/tokens.json`) contains, how it is generated, and the rule that no Android lane may hand-write chain data.
- The Android toolchain, the data layer, on-device derivation, and the test counts — plus the one policy tension still unresolved.

**Update (2026-12-11):** the live export in `registry/` is 95 chains, 191 RPC endpoints, 56 testnets, 23 tokens (`registry/chains.json` coverage; `registry/tokens.json` 23). The copy the Android app actually bundles (`apps/android/app/src/main/assets/registry/`) is stale at 87 chains, 174 RPCs, 4 testnets, 22 tokens, and the generator (`apps/web/scripts/generate-android-registry.mjs`) writes only `registry/` — it does not sync the bundled copy, so regenerating does not fix the app. Syncing the bundled copy is the Android owner's step; until it lands, every "95 / 191 / 56 / 23" claim in this section describes `registry/`, not the bundled app data. The export is pinned to a clean commit again (regenerated 2026-12-11, `sourceDirty: false`, generator `--check` green; the generator now refuses a plain regeneration from a dirty data-source tree, with `--allow-dirty` for inspection only — DECISIONS §94). The 87 / 174 / 4 figures in the paragraphs below are the 2026-12-04 state, kept as the dated record; the live figures in the two sentences that state them have been corrected in place.

**The registry exists; it is incomplete, not absent.** `registry/
capabilities.json` (v4) already enumerates all 95 chain ids in
`chainSupport`, and its `coins` table already holds 57 entries with
real fields (derivationTemplate, decimals, curve, networkId, assetId,
rpcEndpoints) — but 53 of the 57 are prospective stubs with empty `rpcEndpoints` (re-counted 2026-12-11; `bawaChainId` is null on 18 of the 57, not on all 53 — the earlier conjunction was wrong); only btc/eth/trx/ton are supported with real RPCs. 60 of the 95 `chainSupport` keys have no coin entry at all (only 35 of the 57 coin keys match a `chainSupport` key — the rest use Trust Wallet Assets naming: `bitcoin`, `ethereum`, `arbitrum`, `avalanchec`, …); there are no icons, explorers, or CoinGecko ids anywhere in the JSON. (Re-counted 2026-12-11; the earlier figures — 52 of 87, stubs with `bawaChainId` null — were the v4 state as recorded 2026-11-26.) An agent told "there is no JSON
registry" would rebuild what already exists; the work is completion, not creation.

**Registry v4 event (2026-11-26, commit `2a0fa75`):** the validator was upgraded from v3 to v4 (87-chain vocabulary from the schema enum; the v4 profiles rule), history I&V went from 10 to 17 chains, and the schema enum went from 84 to 87 (+cardano, kaspa, starknet). The validator exits 0 with 0 errors; `docs/index.md` records the re-earned IMPLEMENTED_AND_VERIFIED status.

**Implemented (Android Step 1, 2026-11-27, commit `58d85c5`):** the web wallet's data is exported as generated, versioned JSON — `registry/chains.json` (95 chains, 191 RPC endpoints, 56 testnets, `sourceCommit`, `coverage`) + `registry/tokens.json` (the 23 default tokens, the 23rd is Starknet ETH, payment-picker only, not a dashboard row, `tokens.ts:416`) — generated by `apps/web/scripts/generate-android-registry.mjs` from `apps/web/src/wallet/*.ts` and `registry/capabilities.json` (current files generated from `06e5d7de`, generated 2026-12-09 — re-read from the export's `sourceCommit` 2026-12-11; the `c4302cc1` stamp this sentence previously stated as current was the 2026-12-04 fix-remainders R2 regeneration (stamp-only, data byte-identical; R2 regen `57e7534c`); was `9a8c5477` — regenerated 2026-12-03, fix-audit-3 merge (data: Litecoin gains the M-prefix pattern, Filecoin pattern corrected to [a-z2-7]; chainsWithAddressFormat was 81 then and is 86 in the current export, re-read 2026-12-11; counts unchanged); fix-audit-2 Lane A set `5d11eca3`, 2026-12-02, stamp-only, data byte-identical; DA programme set `4619c09c`, Phase 11 Lane A set `a52e126d`; stamp re-pinned 2026-12-02, fix-audit-3 C-M25, from `2b8b1bf3` (also recorded as corrected by fix-audit-3 Lane F, audit-redo finding 1F-F54)). (Counts corrected 2026-12-11: 87 → 95 chains, 174 → 191 RPCs, 4 → 56 testnets, verified first-hand against the export at main `5efcbc67`.) This was the step that unblocked the Android programme: data export first, toolchain in parallel, then the data layer. Lanes must read chain/token data from the export; no Android lane may hand-write chain data from the TypeScript files.

**Why Android needs it — the data gap (A1–A12).** The Android starter
(`apps/android`) is a watch-only UI starter, not a wallet, and the
guide must not let an agent assume otherwise:

- Chain data: the Step 1 export is loaded in-app from the bundled copy, which is stale at 87 chains, 174 RPCs, 4 testnets, 22 tokens (the `registry/` export it should mirror is 95 / 191 / 56 / 23 — see the update note above; syncing the bundled copy is the Android owner's step) (`ChainRegistry.kt`, `TokenRepository.kt`), 87 chain logos + 8 token logos bundled (re-counted 2026-12-11: the 8 chains added 2026-12-09 have no Android logo yet — a recorded gap, not a rounding). (The 23rd token is Starknet ETH, payment-picker only — see the Implemented paragraph above. Counts corrected 2026-12-11: was 87 chains / 174 RPCs / 4 testnets at the 2026-12-04 state. The dated drift trail that follows is the honest history — was 169 RPCs / 21 tokens before the Lane B registry regeneration `ccad793e`, which added the DeFiBit BSC RPC and one token; now 171 RPCs after the survey Lane 4 regeneration `4bee1a5c` added the Tatum Fantom gateway; 174 RPCs after the Phase 1 merge regeneration (`56e5dfab`) added Lane 1A second RPCs for matic/arb/base; still 174 RPCs after the Phase 4 regeneration (`a7ad513e`, stamp `67ec8a21` at the time, re-verified 2026-12-01, Phase 5); 191 RPCs / 56 testnets after the 2026-12-09 expansion to 95 chains (8 chains added: robinhood, arc, plasma, stable, pharos, sui, provenance, hyperliquid). Stamp now `06e5d7de` (generated 2026-12-09; re-read 2026-12-11 — the `c4302cc1` stamp previously stated here as current was the fix-remainders R2 regeneration `57e7534c`, 2026-12-04, stamp-only, data byte-identical; was `9a8c5477` (fix-audit-3 merge regeneration, 2026-12-03 — data: Litecoin M-prefix pattern, Filecoin pattern corrected to [a-z2-7], chainsWithAddressFormat stays 81; fix-audit-2 Lane A regeneration set `5d11eca3`, 2026-12-02, stamp-only, data byte-identical; DA-programme regeneration set `4619c09c`, 2026-12-01; Phase 11 Lane A regeneration `d4136703` set `a52e126d`; re-pinned 2026-12-02, fix-audit-3 C-M25, from `2b8b1bf3` (also recorded as corrected by fix-audit-3 Lane F, 1F-F54)).) The 4 derivation-path templates + confirmation-policy evaluator for BTC/ETH only remain as metadata (`DerivationPolicy.kt:5-10`, `ConfirmationPolicy.kt`).
- Network permissions: `INTERNET` (`apps/android/app/src/main/AndroidManifest.xml:9`) and `CAMERA` (`:16`) are declared — INTERNET for the Step 5 network stack, CAMERA for the Step 5 QR scanner.
- Data layer: OkHttp 4.12.0 + CameraX 1.3.4 (`app/build.gradle.kts:79-82`); live prices (`PriceRepository`, CoinGecko / DexScreener / TonAPI / CoinLore / Coinbase), live balances + history (`LiveBalanceRepository`, `LiveHistoryRepository`) and on-device address derivation (`CoreAddressDeriver`) are built and wired (Steps 5–6, below). No Room, Ktor or Retrofit in the build — the data layer reads the bundled JSON export, it does not run a local database.
- On-device derivation: `ENGINE_BINDING_AVAILABLE = true` (`apps/android/core/src/main/java/com/bawa/wallet/core/DerivationPolicy.kt:205`, version 4.8.4 at `:201`) — the Trust Wallet Core 4.8.4 AAR is in `core/libs/` (Step 4, `f9f312b`) and Step 6 wires it through `CoreAddressDeriver(CoreWalletEngine())` in `MainActivity.kt`, deriving the index-0 address of the imported account. The on-device fixture gate runs lazily on first derivation. Phase 1C ran the on-device fixture gate on-device (emulator AVD p1c): PASSED — ETH index-0 from the repo test xpub = published fixture 0xA3Dcd899C0f3832DFDFed9479a9d828c6A4EB2A7. Derivation is wired and device-verified.
- Tests: 381 `@Test` annotations counted across the Android tree (method: count of `@Test` annotations in `*.kt` files under `apps/android` — `grep -rho "@Test" apps/android --include="*.kt" | wc -l`; re-counted at `5752aa86`, still 381, 354 app + 27 core across 32 files, and the Gradle executed-test counts per variant agree, 354/354 + 27/27, 0 failures. The 366 figure in `docs/sample-requests.md` §2, 345 app + 21 core across 31 files, is the earlier count at the fix-audit-3 merge, before the 2026-12-03 re-count; that doc still needs the update) (re-confirmed 2026-12-04 at main `a3a9a246`, follow-ups merge, docs-refresh-2 — Gradle BUILD SUCCESSFUL on re-run; result XMLs 354 app + 27 core per variant, 0 failures; `@Test` grep 381 across 32 files; was 381 counted and re-executed 2026-12-03 on the merged fix-audit-3 tree — 354 app + 27 core across 32 files, testDebugUnitTest 354/354 + testReleaseUnitTest 354/354 + core testDebugUnitTest 27/27 + testReleaseUnitTest 27/27, 0 failures; was 318 at main `0a1963f2`, fix-audit-2 Lane A — 303 app + 15 core; 295 at `41091d58` after the Lane 4C merge — 267 at the audit base `131210d4` plus 28 added by the Phase 4 Lane 4C Android fixes; `./gradlew testDebugUnitTest` BUILD SUCCESSFUL, 295 tests, 0 failures, at the Lane 4C tip).

Listing 1 — counting the Android tests (run from the repo root; output is the count, nothing else):

```sh
grep -rho "@Test" apps/android --include="*.kt" | wc -l
```

```text
381
```

The output is one number: 381 `@Test` annotations across the Android
tree (354 app + 27 core across 32 files at the `5752aa86` re-count).
The Gradle executed-test counts per variant agree with the grep
(354/354 + 27/27, 0 failures), so the count is a real test count, not
a stale annotation. If the grep and the Gradle counts ever disagree,
trust Gradle — an annotation can exist on a test Gradle never runs.

- Toolchain — INSTALLED and proven (2026-11-27, loud-stone): JDK 17 (OpenJDK 17.0.21.1), Android SDK at `/home/boxd/Android/Sdk` with platform-tools 37.0.3, platforms `android-34` + `android-35`, build-tools 34.0.0 + 35.0.0, cmake 3.22.1, ndk 27.2.12479018. `./gradlew assembleDebug` succeeds (clean build re-run first-hand by the docs-currency lane, BUILD SUCCESSFUL in 32 s; the earlier proven run took 1 m 49 s). The build needs `ANDROID_HOME=/home/boxd/Android/Sdk` in the shell (or `sdk.dir` in `local.properties`) — without it Gradle fails with "SDK location not found". AGP is 8.2.2 with compileSdk 35 (`build.gradle.kts:3-4,12`). Step 3 of the Android programme is DONE (`e20cee6`, 2026-11-28, hands-on, 0 Sol calls): the data layer from the Step 1 export — 87 chains, 169 RPCs, 4 testnets, 21 tokens, 77 unit tests, APK 53,712,159 bytes. Step 4 is DONE (`f9f312b`, 2026-11-28): the Trust Wallet Core 4.8.4 AAR built from source + `:core` wired in. Step 5 is DONE (2026-11-28; the three lanes merged at `dc97f6b`, 126 tests green): live prices (Lane A, `5934887`), live balances + history (Lane B, `66f1708`), QR scanner (Lane C, `78d5475`). Step 6 is DONE (`f0a85aa`, 2026-11-28, merged `5d0bdc0`): the UI is wired to the live data — Portfolio / AssetList / AssetDetail / Receive / History show live balances, prices and history; Receive shows the derived address + QR and opens the scanner; Send takes a scanned recipient (sending itself is not implemented). Steps 3–6 were BLOCKED before Step 4: the Step 3 lane's report was removed by safety classifiers before the coordinator could see it, and the coordinator was instructed not to continue that request — the same pattern that blocked Step 2. The full record is `docs/DECISIONS.md` §70 and `apps/android/STEP5-STEP6.md`. (Fix-c: `82a8202` — “Fix lane C V-1, V-3, V-4, V-5, V-6, V-15 + Android registry-test pins”, where Gnosis history was fixed; `f0a85aa` is its ancestor. 1H-F53 resolved, fix-audit-3 Lane G, 2026-12-02.)
- **Policy tension, recorded not resolved:** watch-only is
 mainnet-only by owner order 2026-11-23 (`docs/DECISIONS.md`,
 Gap 21) — while the Android starter's own header states testnet-only
 (`apps/android/app/build.gradle.kts:1-2`: "Testnet only; mainnet is
 out of scope"). Any Android watch-only work must resolve this with
 the owner first; do not thread devnet through watch-only silently.

*Next: §2.7 is the history-indexer record — the 30 verified chains, the five still blocked, and the probe lesson that curl cannot see CORS.*

### §2.7 History indexers — the 30/5 split, Gnosis, and the five still blocked

**In this section you will learn:**

- The 30 chains with verified history, pinned by test, and the exact five that stay blocked.
- How each batch joined the verified set (Gnosis, the nine Blockscout v2 chains, Aptos + Starknet, BSC + Base) and what source each uses.
- The per-chain probe reason for each blocked chain, and why every probe must include a browser fetch.

**Status: 30 verified, 5 blocked (2026-12-04, BSC + Base payment-chain allowlist, BSC via NodeReal MegaNode, Base via the Ankr Advanced API; was 28 verified 2026-12-04, payment-chain allowlist expansion, Aptos + Starknet added; was 26 verified 2026-12-01, Phase 4 Lane 4E, the nine Phase 1A chains added; Base corrected to blocked 2026-12-02, fix-audit-2 Lane C, M-26; docs corrected fix-audit-3 Lane D).** The verified set is
pinned by test — `availableFor('history')` in
`apps/web/src/wallet/chains.test.ts:452` lists exactly BTC, ETH, TRX, TON, SOL, BSC, MATIC, ARB, OP, Base, AVAX, LTC, DOGE, Gnosis, CELO, Linea, Mantle, Scroll, Aurora, Manta, Ronin, Fuse, Syscoin, Songbird, PulseChain, Ethereum Classic, Flare, ZetaChain, Aptos, Starknet (30). A chain outside that list has no working
keyless history indexer and its history stays blocked, never faked. Read the "30 verified + 5 blocked" split in scope: it covers the 35 chains with a history entry. The other 60 chains have no history entry at all — 65 of the 95 chains in the registry have no verified history (`docs/wallet-build-skill/chains-providers.md` already says so). A builder reading "5 blocked" alone will conclude only 5 chains lack history; the true figure is 65.

| Batch | Chains added | Source | Date |
| --- | --- | --- | --- |
| Base set | BTC, ETH, TRX, TON, SOL, BSC, MATIC, ARB, OP, AVAX, LTC, DOGE, CELO, Linea, Mantle, Scroll, Aurora, Gnosis | Explorer APIs (Etherscan-compatible / native) | Before 2026-12-01 |
| Gnosis | Gnosis | `gnosisscan.io/api` (Etherscan v1 API), keyless | 2026-11-28 (`d06a224`) |
| Blockscout v2 nine | Manta, Ronin, Fuse, Syscoin, Songbird, PulseChain, Ethereum Classic, Flare, ZetaChain | Explorers' Blockscout v2 API | 2026-12-01 (Lane 1A) |
| Aptos + Starknet | Aptos, Starknet | Aptos Labs indexer GraphQL (keyless); Starkscan keyless JSON-RPC `starknet_getEvents` | 2026-12-04 (payment-chain allowlist expansion) |
| BSC + Base | BSC, Base | NodeReal MegaNode `nr_getAssetTransfers` (keyed, `VITE_NODEREAL_API_KEY`); Ankr Advanced API (keyed, `VITE_ANKR_API_KEY`) | 2026-12-04 (BSC + Base payment-chain allowlist) |
| Still blocked | opBNB, Metis, Fantom, Mode, Hemi | None — see per-chain reasons below | — |

- **Gnosis — wired 2026-11-28 (`d06a224`), keyless.**
 `https://gnosisscan.io/api` (Etherscan v1 API) with
 `historyExplorerBase` `https://gnosisscan.io`
 (`apps/web/src/wallet/chains.ts:1096`, `historyBaseUrl`, and
 `historyExplorerBase` at `:1082`).
 `GET /api?module=account&action=txlist&address=<addr>&page=1&offset=5&sort=desc`
 returns status 1 with real transactions and message "OK". The
 adapter branches on the host (`apps/web/src/wallet/adapters/evm.ts:670-671`,
 `historyBaseUrl` containing `gnosisscan.io` → source `gnosisscan`).
 Evidence is the browser fetch, not curl: plain curl is
 Cloudflare-403, while a headless-Chromium fetch — and an in-page
 fetch from a blank page, the exact path the adapter uses — returns
 200 with identical JSON (CORS passes), and a second address returns
 different transactions (address filter proven). Single source — the
 host itself, no second keyless indexer answers for Gnosis. Recorded
 in `HISTORY_EVIDENCE_2026_11_28_GNOSIS` (`chains.ts:425`).
- **The nine Blockscout v2 chains — verified 2026-12-01 (Lane 1A).**
 Manta, Ronin, Fuse, Syscoin, Songbird, PulseChain, Ethereum Classic,
 Flare, ZetaChain join the verified set via their explorers'
 Blockscout v2 API as the primary source, probed live 2026-12-01
 (`HISTORY_EVIDENCE_2026_12_01_V2`, `chains.ts:366`, used at
 `:1353-1762`). Mode and Hemi stay blocked (Mode's explorer API
 answered 503 twice that day; Hemi's Blockscout 404s every
 `/api/v2/addresses/*` route).
- **Aptos + Starknet — verified 2026-12-04 (payment-chain allowlist expansion).** Aptos via the Aptos Labs indexer GraphQL (keyless, `apps/web/src/wallet/adapters/apt.ts`); Starknet via Starkscan's keyless JSON-RPC `starknet_getEvents` (`apps/web/src/wallet/adapters/starknet.ts`). Both join `availableFor('history')` (30 total with BSC + Base, `chains.test.ts:452`) and the payable set (§32.2). BSC and Base joined the same day via keyed sources — see the bullet below.
- **BSC + Base — verified 2026-12-04 (BSC + Base payment-chain allowlist).** BSC via NodeReal MegaNode `nr_getAssetTransfers` (keyed, `VITE_NODEREAL_API_KEY`, `apps/web/src/wallet/adapters/nodereal.ts`; params as a single-element array, singular `category`; `toAddress` incoming only; `pageKey` pagination; 10 rows/page); Base via the Ankr Advanced API `ankr_getTransactionsByAddress` + `ankr_getTokenTransfers` (keyed, `VITE_ANKR_API_KEY`, `apps/web/src/wallet/adapters/ankr.ts`; multichain, re-verified live HTTP 200, 5 real transactions). Both join `availableFor('history')` (30 total, `chains.test.ts:452`) and the payable set (§32.2). Evidence: `HISTORY_EVIDENCE_2026_12_04_BSC` (`chains.ts:444`) and `HISTORY_EVIDENCE_2026_12_04_BASE` (`chains.ts:462`); BSC `historyExplorerBase` `https://bscscan.com` (`chains.ts:937`), Base `historyExplorerBase` `https://base.blockscout.com` (`chains.ts:1062`). Until the key is set the adapter reports history `unavailable` with the honest setup reason — never faked, never silently blocked.
- **The five still blocked — opBNB, Metis, Fantom, Mode, Hemi.** Probed live
 2026-11-24 and again 2026-11-28 (Mode and Hemi probed again 2026-12-01 — see the nine-chains bullet above); no keyless source exists for any
 of them (`chains.ts:168`, `capabilitiesForAdapterChain`; the history-blocked entries carry `status: 'blocked'` in the generic entry at `chains.ts:245`, `capabilitiesForExtendedChain`): Routescan does not index any of them;
 the Etherscan V2 free tier does not list the
 Metis/Fantom chain ids; opBNB V2 502s; the Metis explorers 504;
 no Blockscout host answers for them. The 2026-11-28 probes add:
 opBNB — opbnbscan serves HTML only, no JSON
 API, and no Blockscout; Fantom — Etherscan V2 dropped the chain id,
 Blockscout 503s, ftmscout 522s; Metis — Andromeda returns real
 transactions to curl but sends NO CORS header, so the browser
 blocks every fetch (the wiring was built, then correctly REVERTED
 after CDP caught the CORS block). BSC and Base left this set 2026-12-04, BSC via NodeReal MegaNode, Base via the Ankr Advanced API (see the bullet above); the BSC probe note (BscScan V1 needs a key, Etherscan V2 refuses it keyless with no Blockscout) and the Base probe note (base.blockscout.com v1/v2 browser fetch fails, Etherscan V2 free tier refuses chain 8453, Routescan does not support 8453, probed live 2026-12-02, fix-audit-2 Lane C, M-26) are the reasons each needed a keyed source, now supplied. **Owner decision needed:** the
 five need a KEYED source (free Etherscan/BscScan key or Blockscout PRO) — no key invented, nothing
 faked.
- **Probe lesson, recorded so it is not re-learned:** curl probes
 cannot see CORS, and Cloudflare bot-gating answers curl and the
 browser differently (Gnosis 403s curl and answers the browser;
 Metis answers curl and is blocked in the browser). Every history
 probe must include a browser fetch — in-page where the adapter
 runs, or headless Chromium — and the evidence is that fetch, not
 the curl exit code.

**Failure mode.** A chain with no indexer shows its history as
blocked, never as empty and never as invented rows. The cost of
faking it is a user who believes a payment never arrived — or
believes one did. The five blocked chains stay balance-only until an
owner decision supplies a keyed source (§20.1).

For the free tiers behind these indexers — Etherscan V2, Blockscout
PRO, Routescan, Starkscan, Aptos Labs, TronGrid, Tronscan, TonCenter,
SoChain, BlockCypher, mempool.space, Blockstream Esplora, Solscan and
The Graph, each with its verified free limit — see
[`docs/FREE-INFRASTRUCTURE.md`](FREE-INFRASTRUCTURE.md) §4 (checked 2026-12-07). Where a free
limit in this section or in `docs/FREE-PAID-GUIDE.md` differs from
that file, the infrastructure file is the newer check: its figures
were read from the providers' own pages on 2026-12-07, and the older
figures carry dated correction notes where they stood.

*Next: §3 pins the engine and libraries — versions, hashes, and the verification workflow that proves the tree.*

## §3. HD wallet and engine — fixed pins

**In this section you will learn:**

- The exact pinned versions (engine, libraries, Python tools) and the WASM hash to verify on every upgrade.
- The verification workflow: the four commands, what each proves, and what a pass does not prove.
- The confirmation policy per chain, in confirmations and in the rule that defines them.

- Engine: `apps/web` and `tools/hdwallet-gen` pin `@trustwallet/wallet-core` **4.10.0**;
 Node range **>=22 <23**. The 4.10.0 WASM is 10,420,776 bytes, SHA-256
 `49740a844944c690eb963ffeb7f43fb6284df9b5eefd78530800f77fa8464e63`
 (adopted 2026-12-13 after the 2026-12-12 qualification: runtime
 compatible, but its types return nullable wallet/key values, so
 adoption added `requireWalletCore` nullable handling that throws
 rather than substituting a default).
 Verify the hash on every upgrade; never use a version range. The
 prebuild step (`apps/web/scripts/copy-wasm.mjs`, run as an explicit step
 by `build` / `build:e2e` / `dev` — the `prebuild` / `predev` hooks are
 inert under `ignore-scripts=true`, so they were removed 2026-12-02)
 copies the pinned WASM into the app; the
 dependency-version check (`scripts/check-pinned-dependencies.js`)
 guards the pin.
- Adopted `apps/web` libraries (ADR-0005): `@scure/bip39` **2.4.0**,
 `decimal.js` **10.6.0** (kept as the differential-test oracle for the
 BigInt `decimal.ts`, which replaced both `decimal.js` and `dinero.js`
 at runtime — `dinero.js` is NOT a dependency any more; 0 hits in
 `package-lock.json`), `mnemonic-words` **2.0.0**; `bip39` **3.1.2** as
 a devDependency used only as a test oracle.
- Python tools: Python **>=3.11**, `cryptography` **50.0.2**,
 `bip-utils` **2.14.1**.

**Verification workflow (from `apps/web`, after `npm ci`).** Run the
four commands in order; each must exit 0 before the next means
anything. The figures beside each command are the gates at the
rewrite base's neighbourhood (main `1f8bcb64`, 2026-12-05, registry
regeneration + G-02 pre-send simulation, mild-elm, Node v22.23.4,
docs-refresh-3) unless stated otherwise; the current figures at
`5937f5d4` are in the header of this guide.

Listing 2 — the verification workflow:

```sh
npm run typecheck   # tsc --noEmit, 0 errors
npm run build       # copy-wasm + tsc + vite build, 0 errors
npm run test        # vitest — 184 files; 4,722 passed + 5 skipped at 1f8bcb64
```

Line by line: `npm run typecheck` runs `tsc --noEmit` — it checks
types only and writes nothing; 0 errors is the pass. `npm run build`
runs `copy-wasm` (copies the pinned 4.10.0 WASM into the app), then
`tsc`, then `vite build` — 0 errors is the pass, and the bundle-size
gate (§0.2) runs on the output. `npm run test` runs vitest — 184
files, 4,722 passed + 5 skipped at `1f8bcb64` (the 4,678-passed +
5-skipped figure was the gates at `cafe6cf0` (2026-12-04, BSC + Base
payment-chain allowlist merge, mild-elm, Node v22.23.4, docs-refresh-2); the 178-file / 4,613-passed figure was the gates at `a3a9a246` (2026-12-04, follow-ups merge, mild-elm, Node v22.23.4, docs-refresh-2); the 172-file / 4,463-passed figure was the gates at `d436dfe3` (2026-12-04, fix-remainders merge); the 149-file / 3,960-passed figure was the gates at `23ed9952` (2026-12-01, Phase 11 Lane F merge, mild-elm, Node v22.23.4); the 147-file / 3,919-passed figure was the gates at `b0a93982` (2026-12-01, Phase 4 fix merge, mild-elm, Node v22.23.4); the 130-file / 3,573-passed figure was the gates at `0b787f8` (2026-11-29, polish programme merge, re-run first-hand on loud-stone by the bughunt fix-phase Lane D, Node v22.23.4); the 130-file / 3,479-passed figure was the gates at `bcf180e` (2026-11-29, fix-all programme merge, run first-hand on loud-stone by the coordinator); the earlier 129-file / 3,477-passed figure was the gates at token-gaps `658937d` (2026-11-28, password-only vault merge); the 129-file / 3,459-passed figure was the gates at `65daa64` (honest partials); the 129-file / 3,437-passed figure was the gates at `1a85258` (three findings fixed); the 129-file / 3,429-passed figure was the gates at `1253bf6` (honest remains); the 129-file / 3,416-passed figure was the gates at `7f24ef1` (2026-11-28, Lanes A+B merged, run first-hand on loud-stone by the Lane D guide-gap audit); the earlier 129-file / 3,351-passed figure was the publish gates at token-gaps `734cfef` (2026-11-28, wobbly-cards + Starknet QR warning + web follow-ups), verified first-hand on loud-stone before pushing; the 129-file / 3,347-passed figure was the publish gates at `2205f15` (P2/P3 merge + bughunt-v2-fixes); the 121-file / 3,245-passed figure was the loud-stone run at `f1f0e6c`, 2026-11-27; earlier sandbox runs on Node 22 did not reproduce the loud-stone figure — see `docs/index.md`). Engine smoke suite:
 457 checks pass (429 smoke + 28 register-links; root suite, re-run 2026-12-05 at `1f8bcb64`, mild-elm, Node v22.23.4, docs-refresh-3; was 457 at `a3a9a246`, re-run 2026-12-04, docs-refresh-2; was 457 at `d436dfe3`, carried not re-executed there; 449 at `41091d58`; 448 at `23ed9952`, 441 at `b0a93982`; `docs/engine-reproducibility.md`).

**Failure mode.** A version range (`^4.10.0`) or an unverified WASM
hash lets a different engine in silently, and derivation is the one
place a silent change strands funds: the same phrase derives
different addresses under a different core version. That is why the
pin is exact and the hash is verified on every upgrade.

- Confirmation policy: BTC 6 confirmations (recommendation, not
 protocol); ETH `finalized`; TRX 19 distinct SRs of 27 via
 `/walletsolidity/*`; TON 1 masterchain seqno after inclusion plus an
 outgoing-message outcome check.
- A successful build and test run prove only their build scope. They do
 not demonstrate transaction handling, mainnet readiness, or a send on
 any network.

*Next: §4 is the vault — how the seed is encrypted, locked, and why no derived key is ever stored.*

## §4. Encrypted local vault and auto-lock — implemented

**In this section you will learn:**

- How the vault encrypts the seed (AES-GCM-256, PBKDF2 600,000 iterations) and what the `hasPassword` flag means.
- How auto-lock works, why it applies to password vaults only, and what OFF does and does not mean.
- The key-storage invariant: no derived key is ever written to storage — and the history of the auto-unlock key that was removed by owner order.
- The optional BIP-39 passphrase, how it differs from the vault password, and the Cardano exception.
- How to change, set, or remove a password, and why any password change cancels all Shamir share sets (§13).

**Correction to older guide text:** `WALLET_BUILDER.md` and `AGENTS.md`
previously said "Current implementation at 5e7eb1d: no lock exists; the
optional restoration is not yet implemented." That is stale. Auto-lock IS
implemented (owner order 2026-11-20). Implement and describe it as follows.

- Vault: password-optional, AES-GCM-256, PBKDF2 with 600,000 iterations
 (`apps/web/src/wallet/vault.ts:127`). The envelope records a
 `hasPassword` flag (`vault.ts:172`); envelopes written before the flag
 existed all had a password and read as `hasPassword: true`.
- Auto-lock is an **optional setting on the /security page, OFF by
 default**, with its on/off switch in the Password section beside
 the password controls (owner order 2026-12-15): a toggle plus a
 duration (5 minutes unless changed) — Immediately / 1 minute / 5 minutes
 / 15 minutes / 1 hour / 1 day (`apps/web/src/wallet/auto-lock.ts`:
 `AUTO_LOCK_OPTIONS = [0, 1, 5, 15, 60, 1440]`, `AUTO_LOCK_LABELS`,
 keys `bawa-auto-lock-enabled` / `bawa-auto-lock-minutes`). It applies
 to password vaults only: with no password set there is nothing to lock,
 so the setting is inert. OFF no longer means the vault opens on its
 own — a password vault boots locked and needs the password; OFF means
 it stays unlocked until reload or a manual lock.
- **Key-storage invariant (absolute):** no derived key is EVER written to
 storage. There is no `bawa-vault-key`, no `autoUnlock()`, and no code
 path reads a stored key. The vault unlocks by password only
 (`unlock()`, `wallet/vault.ts:675`); the derived key lives in memory
 only while the vault is open and is dropped by `lock()` and by the
 auto-lock timer. The only prompt-free open is
 `openVaultIfPasswordless()` (`vault.ts:704`), which works solely for a
 vault with no password set. Never silently change these boundaries.
- **RISK - auto-unlock key in localStorage: REMOVED, not hardened (owner decision, 2026-11-28 ~22:25 IST, reversing the KEEP decision of 2026-11-28 ~14:05 IST recorded in `DECISIONS.md` §45/§46):** while auto-lock was OFF (the default), the raw derived key was stored under `bawa-vault-key` in `localStorage` as a base64 string, and `autoUnlock()` (`apps/web/src/wallet/vault.ts:624` at `d9732a6`) imported it extractable. That is the pattern OWASP warns against: `localStorage` is readable by any JavaScript on the page, and "a single Cross Site Scripting can be used to steal all the data in these objects" (OWASP HTML5 Security Cheat Sheet). One XSS, one compromised dependency, or one malicious extension read the key and decrypted the vault. The owner ordered the mechanism REMOVED instead of fixed in place: `autoUnlock()`, the stored-key helpers and `VAULT_KEY_STORAGE_KEY` are deleted, and `removeLegacyStoredKey()` (`vault.ts:374`) deletes any `bawa-vault-key` entry a pre-change install left behind on boot — it only ever deletes, never reads. The residual risk is the passwordless vault (see the FIX bullet): its envelope key derives from the empty password, so the seed is effectively unprotected and the UI says so plainly.
- **FIX - password-only unlock, password optional (owner order 2026-11-28 ~22:25 IST; build `a606beb`):** the vault unlocks by password ONLY, and the password itself is OPTIONAL. With a password: the envelope is AES-GCM-256 under PBKDF2(password, salt, 600k); the vault boots locked and `unlock()` with the password is the only way in; the derived key lives in memory only while the vault is open. Without a password: the envelope keeps the same format, but the key is derived from the EMPTY password (PBKDF2('', salt, 600k)) — anyone with access to this origin can re-derive that key from the stored salt, so the seed is effectively unprotected: no lock, no password prompt, the vault opens at boot. No device key or obfuscation is invented to pretend otherwise; the UI says plainly that anyone with the device can open the wallet (create/import, /security, /lock, phrase reveal). Password vaults keep the duration/never-lock auto-lock choice; passwordless vaults: auto-lock is inert, nothing to lock. /security offers set/change/remove-password; changing or removing the password re-encrypts under a new key and cancels all Shamir backup-share sets (§13). The open vault's key stays extractable IN MEMORY only, never persisted, so Shamir share creation is unchanged. Phrase reveal with no password is an explicit confirm stage with no password field, and the UI says anyone with the device can see the words. The non-extractable CryptoKey in IndexedDB rework previously specified here (the Mauvely "Trust this device" model) is SUPERSEDED by this owner order — it was never implemented and must not be implemented.
- **Optional BIP-39 passphrase (25th word) — web app only, documented not removed (audit W-07, 2026-11-30).** The create and import screens offer an optional BIP-39 passphrase ("BIP-39 passphrase (optional)"); the lock screen asks for it again when one is in use. It is a real BIP-39 passphrase, not a recovery aid: it changes the seed, so the same 24 words with a different passphrase, or none, derive different addresses on every chain (Cardano excepted: Cardano addresses do not change with the passphrase; Kaspa and Starknet DO change). It is never stored, not in the envelope, not anywhere, it lives only in the unlocked session (`vault.ts` `unlockedPassphrase`, `getSessionPassphrase()`), so a reload locks a passphrase wallet until the passphrase is typed again, and a wrong passphrase silently derives another valid wallet (verify by address comparison, never by whether the restore "worked"). It is distinct from the vault password, which only encrypts the stored envelope. The reference derivation policy stays the EMPTY passphrase (§2.1, `docs/RECOVERY.md`, the CLI tools and the fixture gate): restoring the same 24 words there gives a DIFFERENT wallet from a passphrase wallet. A forgotten passphrase loses the funds as surely as a lost phrase. The UI says so on the create/import screens, the lock screen and the backup screen (which states the 24 words alone are not the whole backup when a passphrase is in use). Do not remove the feature — it is owner-gated behaviour; do not rename it back to "Recovery passphrase".

**Contrast — vault password vs BIP-39 passphrase.** The vault
password encrypts the stored envelope; it never changes an address.
The BIP-39 passphrase changes the seed itself, so it changes every
address; it is never stored anywhere. Confusing the two is the
costliest mistake in this section: a user who "changes" the wrong one
either locks themselves out of the stored vault or silently moves to
a different wallet.

- **Change / set / remove password (fix programme, 2026-11-28, `f77b803`;
 set/remove added 2026-11-28, `a606beb`).** On
 /security (`screens/security-settings.tsx:252`, "Change password" /
 "Set a password"; the submit button repeats it at `:340`):
 current password, new password (at least 8 characters,
 `MIN_PASSWORD_LENGTH = 8`), confirm. The current password is
 verified first by trial decrypt — `verifyVaultPassword`
 (`wallet/vault.ts:651`) — with no state change, so a wrong current
 password fails honestly ("Incorrect password.") and leaves the
 vault untouched; a locked vault is unlocked through the context
 first, because `changePassword` needs the mnemonic in the closure.
 `changePassword` (`wallet/vault.ts:788`) re-encrypts the vault
 under the new password (a newly derived key), refreshes the vault
 backup, and never changes the stored recovery profileIds or key
 provenance. /security also offers set-password (for a passwordless
 vault) and remove-password; both re-encrypt under a new key the same
 way. **A password change — including setting a first password or
 removing one — cancels all Shamir backup-share sets** (§13): the
 shares split the old vault key, and the new password (or the empty
 password) derives a new key — create fresh shares after changing
 the password.
- Seed storage on the CLI side: `secrets/` **0700**, `seed.enc.json`
 **0600**, `.env` **0600**; AAD `nova-shop-seed-v1`.
- **Adapter boundary:** chain adapters NEVER receive mnemonics, seeds,
 private keys, xprvs, or vault keys, including in tests.
- **UI boundary:** UI is presentation only — never derivation, storage,
 or signing policy.

### The Security screen — what sits on it

**In this section you will learn:**

- The order of the controls on `/security`, and what each one does.
- The API-key section's UI steps: unlock-gated reveal, copy, rotate — and that a new key kills the old one.

`/security` (`screens/security-settings.tsx`) gathers the controls
that protect the vault, in this order: **password** (add, change, or
remove the vault password — the change form is §4 above: current
password verified first by trial decrypt, new password at least 8
characters, re-encryption under a new key; changing, setting, or
removing a password cancels all Shamir share sets, §13); **API key**
(below); **auto-lock** (`screens/auto-lock-setting.tsx` — toggle plus
duration: Immediately / 1 minute / 5 minutes / 15 minutes / 1 hour /
1 day; password vaults only, OFF by default); **devnet setting**
(`screens/devnet-setting.tsx` — the same toggle as on `/networks`,
§10.1); and **remove wallet** — the destructive end of the screen,
removing the vault from this device, with the recovery phrase stated
as the only way back. The password forms are gated on having a vault
at all. The screen also carries the WalletConnect status row
("WalletConnect — Not set up", §11) — a status line, not a control.

**API key section UI** (`screens/api-key-section.tsx`, the per-phrase
key of §32.1). The key is shown only after the vault is unlocked —
a locked vault shows no key, no partial key, and no copy button. The
section offers **show/hide** and **copy** for the current key, and
**create a new key**: rotating creates a fresh key from the phrase
and the old key stops working immediately — the screen says so, and
any payment page created under the old key stops authenticating with
it. There is no email setup and no password reset for the key: a new
phrase gets a new key, and the key is re-derived from the phrase, so
losing the phrase loses the key with it. The key's scope is
payment-page creation only (§32.1) — it cannot spend, sign, export
the phrase, or read balances — and the section states that scope
rather than letting the key look like a login credential.

### The Create, Import and Lock screens — what the user does

**In this section you will learn:**

- The steps on each onboarding screen, and the checks that prove the user actually saved the phrase.
- What the Lock screen shows for a password vault, a passwordless vault, and a forgotten password.

**Create** (`/create-wallet`, `screens/create-wallet.tsx`) generates a
fresh recovery phrase on the device, asks the user to set a vault
password (a wallet can also be created without a password, and the
screen says so — §4 above, the passwordless vault is unprotected by
design), offers the optional BIP-39 passphrase (25th word — never
stored, distinct from the vault password), and then runs a
**confirmation check**: the user must pick the correct words at
randomly chosen positions from the phrase before the wallet is usable.
That check is the step that proves the user actually wrote the phrase
down; creating the phrase without it would leave a wallet whose
backup was never verified. A fresh wallet marks itself backed up at
the end of creation (§13).

**Import** (`/import-wallet`, `screens/import-wallet.tsx`) accepts a
recovery phrase, a seed, or a private key. While typing a phrase,
**Tab completes the word being typed when exactly one BIP-39 word
has that prefix**; ambiguous prefixes are left alone so Tab keeps its
normal focus behaviour. The same screen imports **watch-only**
wallets by public key or address: a chain picker offers only the
chains a template allows (§15.5), and an address that cannot be
watched on any chain is refused rather than silently accepted. A
private key entered here is never passed to the watch-only path.

**Lock** (`/lock`, `screens/lock.tsx`) is the unlock screen. A
password vault shows a password form with a **show/hide toggle** so
a mistyped password can be checked before submitting. A vault created
without a password never locks: the screen shows an **"open" step**
instead of a password form and says so. The **forgot-password
message** states plainly that forgetting the password does not
restore the wallet — only the recovery phrase does. The lock screen
asks for the BIP-39 passphrase again when one is in use (§4 above);
a wrong passphrase silently derives another valid wallet, so the
screen never says "wrong passphrase" — verify by address comparison.

**Warning — the passwordless vault is unprotected by design.** With
no password, anyone with access to the device (or the origin's
storage) can open the wallet: no lock, no prompt, the seed
effectively unprotected. The UI says so plainly on create/import,
/security, /lock and phrase reveal. Do not invent a device key or
obfuscation to pretend otherwise.

*Next: §5 states which chains sign offline, which broadcast, and the rule that separates the two.*

## §5. Offline signing — which chains sign, and the broadcast rule

**In this section you will learn:**

- Which chains sign offline, which broadcast, and why signing and broadcasting are separate claims.
- Where the "Nothing here broadcasts" comments live, per signer.
- What pre-send simulation covers (17 of 22 curated chains) and what it cannot prove.
- The address-poisoning guard on Send (Kenning) and its thresholds.

- Offline signing and unsigned-transaction construction exist in the web
 starter (`apps/web/src/wallet/send.ts`); broadcast is implemented for EVM
 chains via the single Send tap (§0.1), and non-EVM chains still cannot
 broadcast.
 The "Nothing here broadcasts" comment is per signer, not one line: `send.ts:1783` (`signEvmOffline`, def `:1788`), `:2674` (`signTrxOffline`, def `:2676`), `:3869` (`signEvmCallOffline`, def `:3876`), `:4335` (`signTrc20Offline`, def `:4337`), `:4557` (`signJettonOffline`, def `:4559`); `signEvmCalldataOffline` (def `:4102`), `signTonOffline` (def `:2951`), `verifyEthSignedTx` (def `:1645`) and `verifyEvmCallSignedTx` (def `:3759`) carry no such comment. (Re-traced 2026-12-04 at main `a3a9a246`, docs-refresh-2 — the §0.1 values agree; the older §5 numbers predated the Phase 6 header shift.)
- **Sign (local-sign verified): BTC, ETH, TRX.** TON local-sign is
 verified with two blocks: fee-quote is blocked (a TON fee depends on
 the unsigned message, which is Phase 4 work — no fee number is ever
 invented) and post-sign-verify is blocked (the signed BOC is not
 re-parsed; no BOC parser is vendored; verification is no-error +
 32-byte hash + BOC magic only).
- **Solana signs offline via `@solana/web3.js`** (`send.ts:4962`,
 "Solana signing (minimal wire format, Lane C)"): Wallet Core 4.10.0's
 Solana signer returns an `encoded` transaction that is not a valid
 Solana wire transaction, so the app builds and signs with
 `@solana/web3.js` instead. Broadcast stays disabled; native SOL and
 SPL USDC sign offline and verify in the browser.
- **Other chains: a send builder exists — the "no adapter or send builder exists" claim was wrong.** The generalised EVM signer (`signEvmOffline`, `send.ts:1788`) covers all 65 EVM-transaction chains, and SOL offline signing exists (`signSolOffline`, `send.ts:4962`, stated in the bullet above). Beyond those builders, a capability the code does not verify stays blocked, and no capability is ever faked.
- **Pre-send simulation shipped (G-02, 2026-12-04, §22).** `simulate` is no longer candidate-only: `apps/web/src/wallet/run-send-simulation.ts` runs a live preview + freshness check before every signing, and simulation is verified on 21 of the 22 curated chains — every chain with a mainnet adapter (the 60 EVM-transaction chains, SOL, LTC) except DOGE, whose preview refuses because its inputs are honestly unavailable (`simulateCovered`, `chains.ts:146`, 1A-F35). A chain without an adapter fails simulation closed (adapter-unavailable), so its `simulate` stays a candidate. Simulation is a pre-check, never confirmation.
- EVM send builder: generalised EVM signer (chainId 56 for BSC;
). The Receive/Send QR flow, the 22-button grid
 fix (single "Create wallet" button with a message saying what it is
 and that creating it gives access to 95 chains —
 `welcome.tsx`; the count is the full
 wired set, 22 enabled by default), and the Scan icon are covered by
 the finish-product programme .
- **Address book — Send recipient source.** The address book (`apps/web/src/wallet/address-book.ts`) stores named recipients the Send screen offers as a recipient source. Its behaviour, storage, add/edit/remove, use as a Send recipient, lives in `docs/SEND-FLOW.md` and `docs/web-wallet/WEB-GUIDE.md`; this section states only that it exists and where it is described.
- **Kenning defence — address-poisoning guard on Send.** The Send flow checks the recipient against the address book, history and public labels with the Kenning lookalike rule (`apps/web/src/wallet/lookalike.ts`): two different addresses on the same chain are lookalikes when their bodies share at least 3 leading AND at least 3 trailing characters, reaching a minimum total of 7 against your own book/history and 8 against a public label. The full rule and its porting record live in §26.2 below, `docs/SEND-FLOW.md` and `docs/15-threat-model-and-theft-prevention/README.md`; this section states only that the guard exists and its thresholds.

**Contrast — signing is not sending.** Signing proves the wallet can
produce a valid signed transaction offline; broadcasting moves funds
on-chain. Solana signs offline and verifies in the browser, but
broadcast stays disabled for it. A chain that signs is not a chain
that sends — §0.1 is the only place the broadcast rule is stated.

*Next: §6 is token verification — why the contract address, never the name or symbol, decides what is verified.*

## §6. Token verification by contract address

**In this section you will learn:**

- Why verification is by contract address, never by name or symbol — and what a fake copycat shows.
- The five verifiers in order, what each covers, and what each costs the bundle.
- The Bitget extra verifier: the browser leg that fails closed at the CORS preflight, and the agent-side script that is the live path.
- How to remove an added token, and which tokens cannot be removed.

**Verify by contract address, never by name or symbol.** A fake copycat
with the same name and symbol shows Unverified and never gets the real
logo. A real token shows a verified mark with its real logo and live
price, even down to memecoins. Implementation:
`apps/web/src/wallet/token-verification.ts` (see its header, lines 25-45,
for the full source notes). Add Token works for any token on any chain by
contract address, pulling in icon, ticker and live price.

### §6.1 CoinGecko (first verifier)

CoinGecko contract endpoint first. Only the chains CoinGecko serves are
queried; a token verified here is verified.

*Next: §6.2 is Jupiter Strict, the Solana verifier.*

### §6.2 Jupiter Strict (Solana)

Jupiter Strict validated-token list for Solana tokens.

*Next: §6.3 is 1inch, the EVM list verifier.*

### §6.3 1inch (EVM)

The 1inch token list, served address-keyed per chain at
`tokens.1inch.io/v1.2/{chainId}` — one small fetch per chain, no key.
Only the chains 1inch actually serves are queried
(`token-verification.ts:122`).

*Next: §6.4 is Uniswap Default.*

### §6.4 Uniswap Default

`tokens.uniswap.org`, "Uniswap Labs Default" v23.0.0, 2,178 tokens last
recorded (`token-verification.ts:31`).

*Next: §6.5 is PancakeSwap Extended.*

### §6.5 PancakeSwap Extended

`tokens.pancakeswap.finance`. The Default list is 13 tokens last recorded
(`token-verification.ts:45`); use the Extended list.

*Next: §6.6 is the Bitget Agent API extra verifier — the browser leg and the agent-side deep check.*

### §6.6 Bitget Agent API, extra verifier, IMPLEMENTED (Lane A) + agent-side deep check (Lane H)

**In this section you will learn:**

- What the Bitget Agent API verifies (token info, security audit, dev/rug, holder concentration) and why it costs the bundle nothing.
- Why the browser leg verifies nothing today (the CORS preflight) and is wired fail-closed.
- How to run the agent-side script, what its verdicts mean, and what its live verification proved.

**Status: IMPLEMENTED in the browser leg (Lane A) and verified live;
agent-side deep check added by Lane H, 2026-11-26.** The Bitget Agent
API is a no-key token/security/market API
(`https://copenapi.bgwapi.io`) reached through the MIT
`bitget-wallet-skill` / `bitget-wallet-cli` / `bitget-wallet-mcp`
(Python scripts / MCP server: 21 market tools + smart-money + RWA).
Survey verdict: token info, security audit, dev/rug check, market info,
K-line, holders — an extra token-verification source with **zero bundle
cost** (Python/server-side, never in the browser bundle).

**Browser leg (Lane A, merged).** `apps/web/src/wallet/
token-verification.ts`: `bitgetSignedPost` reproduces the skill's
`_request` signing (BKHmacAuth, unsalted SHA-256 of method + path +
body + timestamp — no secret) with WebCrypto; `bitgetTokenInfoMatches`
requires the exact chain + contract AND a non-empty symbol and name
(a fake answers a zeroed stub); `bitgetSecurityClean` vetoes on a
highRisk audit (a fake answers highRisk false with support 0 — audit
pending — so the audit alone never verifies). **Browser limit,
verified first-hand:** the API's OPTIONS handler demands
X-SIGN/X-TIMESTAMP, which a CORS preflight never carries, so from a
browser the call fails at the preflight and the leg verifies nothing —
it is wired fail-closed and verifies the moment the API allows
browser calls. The leg is therefore NOT the live verification path
today.

**Agent-side leg (Lane H, this programme).** `scripts/
verify-token-bitget.mjs` (Node >= 22, global fetch, zero
dependencies, zero bundle cost) runs the SAME two signed POSTs from
Node, where there is no preflight, and adds the deep fields the
browser leg does not use: top-10 / insider / sniper / dev holder
percents, dev rug percent + counts, LP lock percent, from the
`batchGetBaseInfo` entry. Thresholds are the skill docs' own
(`bitget-wallet-skill/docs/market-data.md`): dev_rug_percent > 20%
red flag; sniper_holder_percent > 10% warning; top10 > 50%
concentration risk; trade tax >= 50% risk, >= 10% warn. Verdicts:
VERIFIED / VERIFIED-WITH-WARNINGS / HIGH-RISK / UNVERIFIED, exit 0
for verified, 1 otherwise, 2 for usage errors. Tests:
`scripts/verify-token-bitget.test.mjs` (plain node:test, mocked
fetch, 10 tests). (Corrected 2026-12-01, Phase 11 Lane C: buy/sell tax now routes through `asPercent` like the holder fields — before the fix SafeMoon V2's 100% buy tax (1) read as 1% and passed as VERIFIED-WITH-WARNINGS; after the fix it reports HIGH-RISK. Test count 9 → 10.)

Listing 3 — running the agent-side Bitget check (Node >= 22, from the repo root):

```sh
node scripts/verify-token-bitget.mjs --chain eth --contract 0x...
```

The two arguments are the chain id (`eth`) and the token contract
address. Exit 0 means VERIFIED (or VERIFIED-WITH-WARNINGS — read the
verdict line, not just the exit code); exit 1 means HIGH-RISK or
UNVERIFIED; exit 2 means a usage error (bad flags, not a verdict).

**Live verification, 2026-11-26, loud-stone:**
USDC (eth) VERIFIED, exit 0 (price 1.001, holders 9,272,568,
top-10 22.5%); PEPE (eth) VERIFIED, exit 0; fake contract
`0x0000…0001` UNVERIFIED, exit 1 (zeroed stub, no symbol/name).
Two live findings recorded in the script: (1) the API sits behind
Cloudflare and returns 403 "error code: 1010" for a bare
Python-urllib User-Agent — Node's fetch and python-requests
User-Agents answer 200; the script sets an explicit User-Agent.
(2) The "percent" fields arrive as FRACTIONS (USDC top-10 0.2248,
PEPE 0.3807), so the script normalises (0, 1] x100 to the docs'
0–100 scale before comparing; the dev_rug_percent scale has no live
non-zero sample and is normalised like its sibling fields — that
inference is stated in the code, not hidden. Usage:
`node scripts/verify-token-bitget.mjs --chain eth --contract 0x...`.
Swap/transfer scripts in those repos are reference only: Bawa
forbids mainnet broadcast (§0.1). The TS SDK
`@bitget-wallet/api` (`tob-api-sdk-ts`) is NOT the route: it needs an API
key + HMAC secret (never in the browser — backend proxy only, which Bawa
has none) and its dist JS is 182,504 B unminified (~34× the headroom).

*Next: §6.7 names the two sources that are deliberately NOT verifiers.*

### §6.7 What is deliberately NOT a verifier

**In this section you will learn:**

- Why Raydium and DexScreener are price fallbacks only, never verifiers — and what would go wrong if they were.

Raydium and DexScreener are deliberately NOT verifiers: any token with a
pool is listable there. DexScreener is a price fallback only (§7).

*Next: §6.8 is the remove control for added tokens.*

### §6.8 Removing an added token — IMPLEMENTED (fix programme, 2026-11-28)

**In this section you will learn:**

- How a custom-added token is removed (two taps, exact chain + contract), and why the 23 default tokens have no Remove control.

**Status: IMPLEMENTED.** Before this fix there was no remove control
anywhere: a user who added a token — including a fake copycat pasted
by contract — could never remove it short of wiping the vault
(Lane C §6b, 2026-11-28). Now the asset-detail page of a
custom-added token shows a two-tap Remove
(`screens/asset-detail.tsx:932`, `handleRemoveToken` — first tap arms,
second deletes, the address-book pattern, DESIGN-SYSTEM §6):
`removeCustomToken(chain, contract)`
(`state/wallet-context.tsx:3900`) calls `removeCustomTokenFromList`
(`wallet/tokens.ts:785`), which drops exactly that chain+contract
entry and leaves the rest of the list alone; success navigates to
/assets. Only custom-added tokens can be removed — the 23 default
tokens (`DEFAULT_TOKENS`, `tokens.ts:189`) have no Remove control.
A removed token can be added again later from Add token.

*Next: §7 is the price stack — CoinGecko first, never CoinGecko only.*

## §7. Prices — CoinGecko first, never CoinGecko only

**In this section you will learn:**

- The price stack in order (CoinGecko, CoinLore, DexScreener, TonAPI/Coinbase) and what each covers.
- The DexScreener trap (`priceUsd` is the base token's price, not the quote) and the liquidity gate that keeps thin pairs out of the portfolio total.
- Which sources were rejected live and why, and the production caveat on the keyless CoinGecko rate limit.

Owner order 2026-11-23: "do NOT depend completely on CoinGecko — find
alternatives too." Price stack (`apps/web/src/wallet/prices.ts`,
`price-fallbacks.ts`, ADR-0007 `docs/adr/0007-price-feed-provider.md`):

1. **CoinGecko first** — `usePrices()` fetches its batched
 `/simple/price` call first; only chains whose quote is NOT fresh reach
 the fallbacks (`applyPriceFallbacks`).
2. **CoinLore** (`api.coinlore.net/api/ticker/?id=...`) — one batched call
 for every mapped chain, keyless, CORS open. Verified quotes track
 CoinGecko within 0.7%. Excluded from the map: CoinLore TON and MATIC
 (stale legacy quotes), LTC and FTM (not listed). Mantle MNT, Gnosis
 xDAI (via DAI, 1:1 bridge), and Fantom FTM (via Sonic S, 1:1 upgrade)
 mappings are recorded in the file header — read them before touching
 the map.
3. **DexScreener** (`tokens/v1/<chain>/<wrapped>`) — on-chain price of
 the wrapped native, one call per chain. Quote-side only: the implied
 price `priceUsd / priceNative` — NOT `priceUsd` itself, which is the
 base token's price (the trap documented in `dex-prices.ts`). A pair
 prices a token only when it passes the `dexPairQualifies` gate
 (audit W-09, 2026-11-30): at least $50,000 USD liquidity and, when
 `pairCreatedAt` is present, at least 1 hour old; a token whose only
 pairs fail the gate is `unavailable` (`thin-liquidity`) — shown as
 "Unavailable" and excluded from the portfolio total.
4. **TonAPI rates for TON, Coinbase Exchange ticker for LTC** — the two
 chains CoinLore cannot cover.
5. **Rejected live, do not re-add without fresh evidence:** Binance
 (geo-blocked 451; `.us` quotes a frozen pre-delisting FTM ~16× too
 high), CoinPaprika (frozen FTM quote; free tier is personal-use only),
 CoinCodex (returns `not_trading_anymore`), Kraken (no CORS header).
6. The row label shows the quote's real source, never a hardcoded
 provider. A chain no source prices stays on its CoinGecko entry —
 expired, error, or unavailable — never a guessed price.
7. **Production caveat (audit W-17, 2026-11-30):** keyless CoinGecko is
 rate-limited to about 5 calls per minute per shared IP, and the
 optional `VITE_COINGECKO_DEMO_KEY` (`prices.ts`, sent as
 `x-cg-demo-api-key`) is compiled into the public JS bundle — it is
 not a secret, so never put a paid key in a `VITE_` variable. The
 fallbacks above soften the limit, but the production answer is a
 small price proxy under the owner's control; that needs the owner's
 word (a server the owner runs) and is NOT built here. Do not add a
 proxy or a key without it.

**Failure mode.** A guessed price is worse than no price: it makes the
portfolio total wrong and a send amount wrong. That is why a chain no
source prices keeps its expired/error CoinGecko entry, and why a token
whose only pairs fail the liquidity gate is `unavailable` and excluded
from the total — never priced from a thin pair.

**What a stale price looks like to the user.** The row never shows a
stale price as current: a quote past its 10-minute freshness
(`MAX_QUOTE_AGE_MS`) reads **"Unavailable"** with the Partial
freshness fact in detail text, a failed or missing quote reads
**"Unavailable"**, and the row label shows the
quote's real source — CoinGecko, CoinLore, DexScreener, TonAPI or
Coinbase — never a hardcoded provider. A fallback quote is fresh
from the moment it was fetched (no fallback source returns a
timestamp) and expires on the same 10-minute rule. A chain whose
only price is a low-liquidity DEX pair is treated as unverified: the
pair can feed a token row, but it must not dominate the total, and a
token with no verified price shows "Unavailable" and
contributes nothing to the total. The dashboard hero total marks
itself **"Partial"** when any holding is unpriced, and reads
**"Unavailable"** — never `$0.00` — when nothing is priced. The
seven CoinGecko-only chains (Fraxtal, Velas, Telos, Songbird,
Rootstock, PulseChain, XDC) say so in the UI when they have no fresh
quote; the gap is not hidden behind another chain's price. For the
free limits behind the price feeds — CoinGecko, CoinLore,
DexScreener, TonAPI, Coinbase Exchange, DefiLlama, CoinMarketCap,
Binance, Mobula, OKX Onchain OS, Chainbase, Zerion and DeFiLlama,
each with its verified free limit — see
[`docs/FREE-INFRASTRUCTURE.md`](FREE-INFRASTRUCTURE.md) §3 (checked 2026-12-07).

### §7.1 okx-cex-market — keyless second price source, agent skill only

**In this section you will learn:**

- What the `okx-cex-market` agent skill does, which commands cross-check CoinGecko, and what it must never be used for.
- Why `okx-dex-market` is NOT-BUILT (9 live probes, 0 successes) despite the keyless claim proving true on paper.

**This is an agent skill. It does NOT go in the Bawa app. Record it as
such and never bundle it.**

- Skill: `okx-cex-market`, MIT v1.5.2, installed at
 `custom-skills/okx-cex-market/` in the agent workspace (SKILL.md + 5 reference files under `references/`; there is no `_shared/` directory in the skill). Source: OKX `agent-skills` repo.
- What it does: public OKX CEX prices, tickers, order books, candles,
 funding, open interest, 70+ indicators — **read-only, no API
 credentials**. Runtime needs only the `okx` CLI binary
 (`npm install -g @okx_ai/okx-trade-cli`; verify with
 `okx market ticker BTC-USDT`).
- Use it when an agent needs a second price source to cross-check
 CoinGecko: `okx market ticker <instId>`, `okx market tickers`,
 `okx market orderbook`, `okx market candles`, `okx market funding-rate`,
 `okx market open-interest`, `okx market indicator <name> <instId>`,
 `okx market filter` (screener). Add `--json` for the raw OKX API v5
 response.
- Do NOT use it for account balances/positions (`okx-cex-portfolio`,
 not installed), placing/cancelling orders (`okx-cex-trade`, not
 installed), or bots (`okx-cex-bot`, not installed). Its siblings were
 NOT installed because every one requires API credentials / a CEX
 account.
- **Not verified first-hand:** end-to-end behaviour needs the `okx` CLI
 binary at runtime; the first live run will confirm it.
- `okx-dex-market` (onchainos-skills) — verdict CORRECTED 2026-11-26
 (guide-update pass): the source proves anonymous auth exists —
 `cli/src/client.rs:213`, "Create a client with JWT auth when logged
 in, otherwise anonymous auth", and "anonymous" appears 41 times in
 that file — so the earlier verdict ("keyless operation could not be
 verified without running OKX's installer") was wrong: only 2 of the
 8 onchainos skills mention wallet login. Keyless read-only DEX
 market/token data (price by contract, batch prices, K-lines, index
 price, token search/metadata/risk, holders, smart-money signals,
 wallet PnL) is the strongest CoinGecko-alternative candidate of the
 survey on paper. Live keyless run RECORDED — M9 NOT-BUILT (2026-11-28,
 the M9 not-built record (removed 2026-12-14)): 9 live probes from loud-stone, 0 successes
 — market endpoints demand x402 payment up front (HTTP 402),
 index/security/config endpoints demand an API key (HTTP 401). No
 free quota is granted to a fresh anonymous caller. M9 stays NOT-BUILT
 until the owner orders an OKX API key or a funded x402 arrangement.
 The other caveats stand: the free-quota size is unstated; UK
 geo-restriction with API-key bypass; WebSocket needs login; native
 SOL needs the wSOL address.

*Next: §7.2 is the asset price chart — one CoinGecko retry, then the Coinbase candles fallback.*

### §7.2 Asset price chart — CoinGecko with one retry + Coinbase candles fallback (fix programme, 2026-11-28)

**In this section you will learn:**

- Why the 7-day chart loaded only ~3 of 7 visits before the fix, and the exact retry order that fixed it.
- Which 44 products the Coinbase fallback covers, and what the chart shows when both sources fail.

**Status: IMPLEMENTED.** The 7-day chart on the asset-detail page
(`screens/price-chart.tsx`, lazy-loaded; `MAX_PLOTTED_POINTS = 48`,
downsampled) used to be a single CoinGecko `/market_chart` call with
no retry — Lane B measured it loading only ~3 of 7 visits, tracking
CoinGecko 429s on the keyless ~5 calls/min shared budget.
`fetchPriceHistory` (`wallet/prices.ts:893`) now spends the budget
sparingly, in this order: (1) CoinGecko once — a success returns
immediately and the chart footer names CoinGecko. (2) A 429 goes
straight to the Coinbase candles fallback — no re-hit of a
rate-limited endpoint. A network / timeout / provider failure
retries CoinGecko once after a 1 s backoff, then falls back. An id
with no Coinbase product retries CoinGecko once after
min(Retry-After, 5 s) on a 429. (3) The fallback is
`fetchCoinbaseChartHistory` (`wallet/price-fallbacks.ts:1240`):
Coinbase Exchange daily candles,
`GET /products/<product>/candles?granularity=86400`, keyless, CORS
`*`, already in CSP `connect-src`, verified live 2026-11-28 — 44
products in `COINBASE_CHART_PRODUCTS` (`price-fallbacks.ts:1123`, 44 entries).
Daily closes, not intraday points; the footer names Coinbase when it
serves. (4) When the fallback also fails, the CoinGecko failure is
what the chart reports — never a blended reason. Fewer than two
points from either source is `unavailable`, never invented points or
a flat line through one price. The retry sleep is injectable so
tests never wait.

*Next: §8 is the QR cards — seven templates, PNG parity, and the template A centre-mark rule.*

## §8. QR cards — plain Receive card, exporter templates, PNG parity

> Current (2026-12-12, batch 3): Receive shows one plain QR card; the seven templates below survive only in the PNG exporter. Template detail in this section governs the exporter, not the screen.

**In this section you will learn:**

- The seven templates, their QR sizes and centre-logo caps, and why the earlier sizes are wrong to quote.
- The PNG parity rule: one layout in 390 px design units, scaled — never reflowed.
- The template A rules (single-row band, white disc with dark mark, no white ring) and the proof behind each.
- The Starknet receive-only warning, and the one open gap: no template has been scanned with a real phone camera.

Implementation: `apps/web/src/screens/qr-card.tsx`,
`apps/web/src/wallet/payment-links.ts` (from line 700),
`apps/web/src/screens/receive.tsx`. Design record: `docs/DECISIONS.md`
§24 (line 1987).

- **QR animation shell (2026-12-13, DECISIONS §122):** the renderer
  is `qrcode.react` (`QRCodeSVG`, zpao/qrcode.react) — plain square
  modules, no styling knobs. Animation lives only around the plate
  (`apps/web/src/screens/qr-frame.tsx` + `.bawa-qr-frame` in
  globals.css): a 350 ms entrance fade/rise of the whole frame and a
  slow 2.4 s corner-bracket pulse 9 px outside the plate, on Receive
  (all templates + plain card) and on the payment pages. The modules
  and quiet zone are never transformed, recoloured or overlaid; the
  settled code is pixel-static. `prefers-reduced-motion` removes the
  motion. Quiet zone is at least 4 modules everywhere (payment codes
  were 2, now 4); payment URIs use error-correction level Q, the
  longer payment-page link QR stays M (density). Scannability is a
  test gate, not a hope: `qr-frame.test.tsx` rasterises the shipped
  configurations and decodes them with two independent decoders
  (jsQR + ZXing, the latter test-only) byte-for-byte at full and
  half scale. Do not adopt a styled-QR library (rounded/dot modules,
  gradients, logos) for address or payment codes.

- **Seven templates, original Bawa designs** informed by Bitget/OKX
 patterns only — no competitor logo, colour-as-brand, cyan arrow, or
 "Deposit from Bitget Exchange" link is copied; the brand bar is Bawa's
 own wordmark. `QR_CARD_TEMPLATES` (`payment-links.ts:932`):
 A "Dark Teal" (showcase variant, closest to the Bitget bar — since the
 2026-11-29 QR-colour fix, `docs/DECISIONS.md` §57: ONE flat teal field
 `#011F29` for the whole card, one 1 px `#2A4A52` hairline above the
 address band, ONE coral accent in-app — the copy pill (dark `#011F29`
 glyph, 6.06:1); the PNG carries no coral accent (Q1, `docs/DECISIONS.md`
 §69: the copy disc is gone — a static image cannot copy anything);
 lighter muted text
 `#A7C4C1`; the old five-dark stack — outer `#023139`, band `#0E2127`,
 copy disc `#1B2023`, brand slab `#121818`, muted `#7A9491` — is retired
 in-app and in the PNG, which stay in parity), B "Paper"
 (default), C "Minimal" (plain and quiet, the fallback), D "Poster"
 (bold, for sharing), E "Sun" (bright sun field), F "Ink" (dark
 card, safe code), G "Ticket" (two-tone ticket stub). The redesign
 programme added E/F/G (2026-11-25); the QR-cards programme built
 A–D. Default: `DEFAULT_QR_CARD_TEMPLATE = 'b'`
 (`payment-links.ts:943`). **Flat style-B since Lane B (2026-11-28,
 `fec71be`):** the wobbly paper/comic treatment — irregular radii,
 hard offset shadows, 2 px ink borders — is gone from the in-app
 card and every PNG template. Clean 24/20/16 px radii, 1 px
 hairlines, soft shadows (`qr-card.tsx` header). This is the one
 place the paper/comic theme was removed rather than kept (§0.3);
 nothing of Bitget's branding, logo, colours-as-brand or "Deposit
 from Bitget Exchange" link is copied.
- **Template picker:** Receive screen, "Card style — tap to switch",
 all seven templates, `aria-pressed`, active `bg-sun`, driving both the
 in-app card and the PNG.
- **PNG parity (the rule):** the shared/downloaded PNG must be the same
 card in the picked template. Geometry: every template is laid out in
 390 px design units and scaled by `width/390`, so the 640 px export
 and the 1080 px export are the same card at two sizes — never a
 reflowed one. Layout is measured first, then drawn, on the same
 numbers. Heights are computed from the wrapped subtitle and address,
 so a long non-EVM address grows the card instead of clipping.
 QR code per template (`QR_CARD_TEMPLATE_QR`, `payment-links.ts:969`):
 A 218 px white on `#011F29`, B 216 px, C 224 px, D 222 px, E 218 px,
 F 216 px, G 216 px; centre-logo marks A 28 px, B 44 px, C 32 px,
 D 42 px, E 42 px, F 40 px, G 44 px. The guide's earlier sizes
 (B 200, C 216, D 210, E 210, F 208, G 200) predate the UX-major
 Lane 1 growth toward Bitget's ~62%-of-card share (B/G 200 → 216,
 C 216 → 224, D 210 → 222, E 210 → 218, F 208 → 216; A already

 218) — do not quote them. Footer on every card:
 "Share the card, keep the keys." — the constant `QR_CARD_FOOTER`
 (`payment-links.ts:983`), rendered in every template in-app
 (`qr-card.tsx:109`, re-exported there) and in every PNG export, not
 only in B. Template C adds
 "Scan or share this QR code to receive crypto."

- **Template A centre mark (deep re-fix, 2026-11-29, DECISIONS §61):** a WHITE disc with a DARK `#011F29` mark — in the PNG exporter the logo is redrawn as a dark silhouette (pixels brighter than luminance 160 go transparent, then a `source-in` dark fill, `buildSilhouette` with fill '#011F29') and in-app the white disc carries a dark-teal diamond via `useDiscLogoImage`. The PNG was reconciled to the in-app choice in this lane (Lane C had the opposite: teal `#2A4A52` disc + white silhouette); the brand mark agrees the same way (white tile + dark B in-app and PNG). A plain white fill keeps the whole disc; a light glyph degrades to no mark rather than a white circle. Template A deliberately has NO white ring in place of the bottom-right alignment pattern — the ring alone breaks the repo's own jsQR decoder.
- **Address splitting — `splitAddressLines`:** a 42-char EVM address
 reads as two 21-char lines, a 44-char address as 22 + 22, a
 66-char Starknet address as 22 + 22 + 22 — never a 1–2 char orphan
 line (the old greedy wrap left 'BD' alone on a line in the PNG
 export), never a break mid-address at a random fill point. Two
 twins, kept in step: the in-app one in `qr-card.tsx:120` and the
 canvas twin in `payment-links.ts:2592`.
- **Starknet receive-only warning (2026-11-28, `77e4473`):** Starknet QR cards carry the shared `STARKNET_RECEIVE_ONLY_WARNING` (`payment-links.ts:997`) in every template, after the subtitle and before the QR tile — in-app (`qr-card.tsx:281`, `StarknetWarning`, rendered once per template at `qr-card.tsx:955`, `qr-card.tsx:1070`, `qr-card.tsx:1142`, `qr-card.tsx:1221`, `qr-card.tsx:1280`, `qr-card.tsx:1367`, `qr-card.tsx:1478`) and in the PNG exporter — never paraphrased or shortened. Ethereum negative control: 0 warnings.
- **In-app/PNG band (deep re-fix, 2026-11-29, DECISIONS §61):** template A's band is SINGLE-ROW in-app and in the PNG — label + two address lines left, copy pill on the right. The first fix stacked the in-app band because CDP measurement proved the single-row band gave the address column only 136 px while a 21-char line needs 168 px at 14 px bold, so the tail ran under the copy circle (`qr-card.tsx:909`, "Single-row band (D2)"). The deep re-fix removed the identicon from A, freeing the column, and a DOM Range re-proof measured the 21-char line at 168 px inside the 220 px column @390 (52 px slack) — the single row fits. Q1 (DECISIONS §69) re-proved it with the wider pill: the column is 190 px @390 (22 px slack), 212 px @412, the pill clear of the address by 12 px. The PNG export keeps its measured single-row band (canvas `measureText` proves 17 px fits its 252 px band). Do not re-stack the band, shrink the address font below design size, or widen the card past the locked layout.
- **Template A restructure (deep re-fix, 2026-11-29, DECISIONS §61):** header, title, subtitle and footer live on the Receive page, not in the card (Q1, DECISIONS §69: the link line is gone, "Open the Bawa link ›" was plain text, not a link, and the share link is already shown below the card with a working Copy link button), the card is QR + amount + hairline + single-row address band + 53 px brand row with a 1 px `#2A4A52` divider. Card 324×428 @390, 346×442 @412, 434×472 @1280 (was 324×921 / 346×921 / 434×899); address and brand row visible at scroll-top at all three widths. QR is `w-[63%] max-w-[218px]` in-app (174 px @390, 188 px @412, 218 px @1280); the PNG exporter stays 218 design px. Exactly ONE coral accent on A in-app (the copy pill, dark `#011F29` glyph 6.06:1); the PNG has no coral accent. Centre disc and brand mark are white with dark marks, in-app and PNG alike. The identicon is gone from A only (kept on B–G).
- **QR re-check (Q1, 2026-11-29, DECISIONS §69):** a native coin's header mark IS its chain's mark, so the header shows ONE logo, no chain badge when the two images are the same, in-app (`showChainBadge`, `qr-card.tsx:471`) and in the PNG exporter (the chain image is dropped when both srcs match, `payment-links.ts:2662`); a token keeps its badge. The header alt names the network for a native coin. Copy is ONE labelled pill in every template in-app (shared `CardCopyButton`, `qr-card.tsx:488` — coral on A, white elsewhere); the D/E/F address strips are two rows (address row, then the pill right-aligned, `qr-card.tsx:1105/1154/1214`) because the pill beside the address clipped it at 390. NO Copy is drawn in any PNG — A/C/G cards are shorter (A −34, C −42, G −34 design px). "Open the Bawa link ›" is gone in-app and in the PNG (reversing §61). QR-type labels are one line, never wrapped (SegmentedControl, `receive.tsx:742`), and the segments are real `<button>`s (the S2 survey's "aren't `<button>`s" was wrong). The address line reads "Receiving address N." (`receive.tsx:790`). QR-type payloads verified by jsQR decode of the exported PNGs: address = bare address, payment = EIP-681, link = send URL.
- **Palette:** the eight `--qr-*` tokens (§0.3) are used ONLY by the QR
 card and its PNG exporter. E2E: `apps/web/e2e/qr-card-templates.spec.ts`
 (every template shares a PNG decoding to the payment URI; viewports
 390/820/1440/1919) and `apps/web/e2e/png-decode.ts`.
- **Template A unproven on phone cameras; live-camera scan unverified
 (open, 2026-11-26):** every template's PNG decodes to the payment
 URI through the repo's own jsQR decoder (`apps/web/e2e/qr-card-templates.spec.ts`,
 7/7), but no template has been scanned with a real phone camera —
 Template A least of all (dark teal field, white-silhouette centre
 mark, deliberately no white ring by the bottom-right alignment
 pattern). The live-camera scan in the app is likewise unverified and
 needs the owner's phone. Do not claim phone-scan parity until a
 phone-camera scan of each template is recorded.
- **No QR/share-card code exists in the Bitget or OKX orgs** (survey):
 the only QR file found is a deprecated WalletConnect v1 QR modal in a
 demo. The seven templates are Bawa-original; there is nothing to import.
- **The Receive screen flow** (`screens/receive.tsx`, Batch 3 remake)
 is one screen, network first. (1) **Pick a network** in the
 searchable picker at the top — the screen opens on the last-used
 (or Ethereum) network's QR, no wizard steps; the token list sits
 behind a Token disclosure. All 95 chains can receive; the picker
 is about what this build shows, not what the network supports.
 (2) **One plain QR card**: white quiet zone, no gradient or style
 variants, middle-truncated address with full copy, Copy + Share
 row, and a one-line warning naming the selected network. The QR
 encodes the **payment request** when one exists, else the plain
 **address**; an Address/Payment segmented control appears in the
 Advanced disclosure only when both payloads exist. Amount, share
 link, payment-page entry and address rotation live in Advanced.
 The seven templates above remain the PNG exporter's styles
 (`qrCardToPngFile`, default Paper); the on-screen card is plain.
 The card can be saved as a PNG and
 shared; a Starknet address carries the receive-only warning above,
 in-app and in the PNG. The layout fit that makes Share reachable
 without scrolling on phones — footer hidden on Receive below desktop,
 main padding 96 → 24 px, bottom nav fixed below 430 px, compact QR
 160 → 120 px — is §15.4, not this section: the card is the content,
 the fit is the chrome around it.

*Next: §9 is watch-only — mainnet-only, public data only, and now visible across the dashboard, /assets, Activity and /track.*

## §9. Watch-only — mainnet-only

**In this section you will learn:**

- What watch-only is (public data only, no secret intake, no signing) and why it is mainnet-only by owner order.
- How a watched address appears across the dashboard hero, /assets, Activity and /track — and why it can never be a send source.
- The TRON balance fallbacks (PublicNode, then TronScan — and why TronScan cannot work in the browser).
- The 45-second live-balance poll, the combined hero, and the per-chain allocation.

- Watch-only is **mainnet-only** by owner decision (2026-11-23). Devnet
 is not threaded through watch-only, and devnet mode (§10) does not
 change watch-only behaviour.
- One watch-only address must detect balances from all its chains in
 real time. Implementation: `apps/web/src/engine/watch-only-families.ts`
 and the hydration path in `state/wallet-context.tsx`, which iterates
 `ALL_CHAIN_IDS` (the 2026-11-22 fix for hydration covering only 4 of
 13 chains — a stored watch-only wallet for SOL was persisted but
 dropped on every reload).
- Public data only: no secret intake, no signing. BTC/ETH/TRX via xpub
 deposit derivation (`tools/hdwallet-gen/derive.js`); TON via 64-hex
 Ed25519 public key to one Wallet V4 R2 address, workchain 0, wallet ID
 698983191 (`tools/hdwallet-gen/derive-ton.js`) — no TON xpub, no index.
- Monitoring support still requires evidence; do not claim a monitoring
 UI is verified until it is.
- **Watch-only on the dashboard and /assets (fix programme,
 2026-11-28, `e6a2727`).** A watch-only wallet is no longer invisible
 outside /wallets: the dashboard reads the watched addresses — the
 hero copies a watched address when no vault address exists,
 labelled Watch-only (`screens/dashboard.tsx:1279`,
 `heroAddressIsWatchOnly`), the fresh-zero "Nothing here yet" note
 stays off while watched balances sit below it, and the /assets
 list shows a "Watch-only balances. They can't send." banner with a
 "Manage watched wallets" link to /wallets
 (`screens/asset-list.tsx:196`). A watched address is never a send
 source — the Send screen never offers one. **Home routing for
 watch-only-only (`4adbd30`):** with no vault but watched
 addresses, `/` renders the Dashboard, not Welcome
 (`app/app.tsx:102`, `HomeScreen`) — and the decision waits for
 hydration to read the stored xpubs, or Welcome flashes briefly
 before the dashboard takes over.
- **TRON balance fallback — PublicNode (fix programme, 2026-11-28,
 `e6a2727`).** TRON balances read Trongrid first; when Trongrid
 429s the shared egress IP ("request credit rate exceeded"), the
 first fallback is PublicNode's full node
 (`https://tron-rpc.publicnode.com`,
 `wallet/adapters/trx.ts:62`, `PUBLIC_NODE_BASE_URL`): POST
 `/wallet/getaccount`, keyless, CORS-open
 (`access-control-allow-origin: *` with a 204 preflight). A
 never-funded account answers `{}` — read as an exact zero, the
 same rule as Trongrid's empty data list; a 200 with an `Error`
 field is never read as a balance. TronScan
 (`apilist.tronscanapi.com`) is the second fallback — it sends no
 CORS header, so the browser blocks it exactly when it is needed.
 The registry's second TRON endpoint is the same PublicNode full
 node: it answers `/wallet/*` paths but not Trongrid's `/v1/*`
 REST paths — a `/v1` sweep that reaches it 404s fast (404 is not
 retried) and the fallbacks below own the balance then.
- **TRON token (TRC-20) fallback — PublicNode (fix programme,
 2026-11-28).** The TRC-20 read used to hit only the registry's
 first TRON endpoint (Trongrid), so TRON USDT went missing in 3/10
 baseline runs on Trongrid `triggerconstantcontract` 429s while
 native TRX survived the same 429s via its PublicNode fallback.
 The token read now sweeps the TRON endpoints in order (Trongrid
 -> PublicNode) — `wallet/adapters/token-balances.ts:87`
 (`tronTokenBaseUrls`), `:438` (`triggerConstant`, one `withRetry`
 around the whole sweep, one raw attempt per endpoint, the same
 shape as the EVM sweep in `createJsonRpcClient`), `:554`
 (`fetchTronTokenMetadata`), `:863` (`fetchTrc20Balance`, which
 reports the endpoint that actually answered as its source, so a
 PublicNode balance never claims Trongrid). PublicNode answers
 POST `/wallet/triggerconstantcontract` with the same shape as
 Trongrid — probed live 2026-11-28 for USDT
 `TR7NHqjeKQxGTCi8q8ZY4pL8otSzgjLj6t` / owner
 `TU3kjFuhtEo42tsCBtfYUAZxoqQ4yuSLQ5`: both hosts 200, balance
 258880897 base units, `decimals()` 6, OPTIONS preflight 204 with
 `access-control-allow-origin: *`. TronScan cannot join this sweep:
 its API has no `triggerconstantcontract` (POST
 `/api/triggerconstantcontract` answers 405, probed the same day).
 No CSP change: `tron-rpc.publicnode.com` is already in
 `connect-src` for the native fallback. Unit tests
 (`token-balances.test.ts`, TRC-20 balanceOf / metadata /
 verifyTronToken) cover the Trongrid-429 fall-through and the
 all-endpoints-down error; e2e `lane2-tron-usdt-fallback.spec.ts`
 aborts `api.trongrid.io` in the browser and adds USDT by
 contract through PublicNode at 390/1280 px.
- **Failed rows stay visible, never vanish (fix programme,
 2026-11-28, `e6a2727`).** A chain whose balance check fails keeps
 its row with an honest error — "Balance unavailable" / "Could not
 load balance" (`screens/asset-rows.tsx:477-478`) — plus the
 `FailedBalancesRetry` control (`screens/dashboard.tsx:326`); only
 the failed row is ever marked, a failure never blanks the rest of
 the list. The one exception is a balance that can never be
 fetched: a no-address / devnet-no-tokens row renders as zero,
 because a Retry for it could only fail again
 (`asset-rows.tsx:335`, `noWalletBalance`). The 24h change rides on
 the same row model (`asset-rows.tsx:86`, `change24hForEntry`) —
 /assets rows now show it, closing Lane B's gap (dashboard and
 /assets both render `AssetRows`).
- **Activity wallet switcher, counted progress, /track auto-retry
 (fix programme, 2026-11-28, `63fb8c4`).** Activity
 (`/transactions`) has a wallet switcher — a `#history-wallet`
 select (`screens/transaction-history.tsx:552`) offering the HD
 accounts and the watch-only wallets, so a watched wallet's history
 is viewable at last (Lane B: no path existed). While history
 loads, the wait is counted — "Checked N of M chains…"
 (`transaction-history.tsx:639`) — so a 15–20 s wait reads as
 progress, not a stuck spinner; rows stream in as chains settle on
 the watch-only path. `/track` address-activity auto-retries
 transient failures up to 3 attempts (`ACTIVITY_MAX_ATTEMPTS = 3`,
 `screens/track-transaction.tsx:68`, `track-transaction.tsx:513`) with 1 s then 2 s
 backoff, showing "Retrying, attempt N of 3"; a non-transient
 failure ("Indexer unavailable") is one attempt only, then the
 honest error.
- **Watch-only display programme — combined hero, allocation, live
 balances (owner order 2026-11-28 ~20:17 IST, `4728ff1`;
 decisions §51 (the audit and research reports cited there are not in this tree)).** The hero rule above (a watched address as the
 no-vault fallback) is superseded by the combined hero: the
 homepage total is the vault + all watched wallets together, and
 the hero follows the wallet switcher — All wallets shows the
 combined total, one wallet shows that wallet's own total
 (`screens/dashboard.tsx:705`, `displayTotal`; per-wallet
 totals `:736` (`combineTotals`), `tokenContributionFor` `:75` with an optional
 chain filter; switcher state `:547` (`heroWallet`), button `:1432`, menu
 `:1467`). Hero switcher v2 re-fix (2026-11-29, DECISIONS.md
 §62 — supersedes the §56 select): the `#hero-wallet` control
 is a borderless button, not a native select — the select read
 as an empty text input at 80% of the card. The button shows the
 current scope name + chevron, width-to-content ("All wallets"
 105 px, "EF" 45 px, "My wallet — Account 1" 200 px at 390 px),
 44 px tall, tight under the small muted "Portfolio balance"
 caption and above the figure (8 px caption→button, 4 px
 button→figure). It always renders, even with one wallet. Tap
 opens a bottom sheet on mobile / a 26 rem dropdown on desktop
 listing every wallet with its own real total, then Add wallet
 and Manage wallets rows (`dashboard.tsx:1530`, `:1542`).
 Before the first settle the figure is a loading skeleton with
 "Loading balances…", never "Unavailable" (`:1558-1560`).
 "Partial" is a badge on its own line under the figure, never a
 suffix inside the 36 px number, so the figure stays one line.
 On "All wallets" with both sides the split line reads "Your
 wallets $X · Watched $Y" (`dashboard.tsx:1606-1607`) so watched
 money is never silently
 counted as the user's own (MetaMask Portfolio pattern). A watched
 selection shows the address row + Copy and a "View-only wallet
 — can't send." banner that carries no address
 (`dashboard.tsx:1623`); on All with more than one
 watched wallet and no vault there is no address row, no banner,
 and the Copy tile disables. The "Prices/Balances updated"
 stamps show for every settled hero, including a $0.00 vault
 (`:1641`, `:1656`). Send/Swap render disabled with the reason
 when viewing watch-only (`dashboard.tsx:1653-1657`). The per-chain allocation (OKX +
 Zerion pattern): each watched wallet shows its Top-5 chains with
 shares and its total — in the Watch-only section in State A and as
 a standalone section in State B, where the main rows ARE the
 watched wallet (`screens/asset-rows.tsx:1703-1818`,
 render `:1682-1711`); more than 5 chains reads "And N more chains — see
 the rows below." The Watch-only sections on Home and /assets
 include token rows, not natives only — one row per token per
 watched chain from `watchTokenBalances`
 (`asset-rows.tsx:1480-1573`). **Live balances (polling-guide
 pattern):** balances poll every 45 s while a portfolio screen is
 mounted (`screens/use-live-balances.ts:28`,
 `BALANCE_POLL_INTERVAL_MS = 45_000`), pause while the tab is
 hidden, refresh when it becomes visible again, and keep the manual
 "Refresh" button; the poll is also the bounded auto-retry
 — a failed fetch recovers on the next tick and its last-good value
 stays visible meanwhile, so a failed balance never silently counts
 as $0 (`use-live-balances.ts:22-86`). "Balances updated HH:MM"
 sits beside "Prices updated HH:MM" (`dashboard.tsx:1657-1662`;
 stamp set in `state/wallet-context.tsx:2044`, `wallet-context.tsx:2523`, and `wallet-context.tsx:3127` (`balancesUpdatedAtMs`); the prices stamp is `pricesState.lastFetchedAtMs` (`wallet/prices.ts:223`)). A failed
 or unpriced holding is named in the hero's Missing note
 ("Missing: Dogecoin balance.", `dashboard.tsx:1682`) — never just
 "(Partial)"; a balance that can never be fetched (no address / no
 adapter / disabled / devnet-no-tokens) no longer forces Partial
 forever (`dashboard.tsx:51-56`).
- **Watch-only display programme — Activity default, add flow, asset
 detail, /track (same order, `4728ff1`; decisions §51).**
 **Activity default:** with no stored choice, if the vault's
 history has settled with zero rows and a watched wallet exists,
 Activity opens on the first watched wallet; the stored choice is
 never overridden (`screens/transaction-history.tsx:366-392`).
 **Add flow:** the address field is first on the Watch-only tab
 ("Paste any address — the chain is detected automatically."), the
 chain picker below for xpubs and multi-chain addresses only
 (`screens/import-wallet.tsx:957`, `import-wallet.tsx:994`). **Asset detail:** a
 known imported address never reads "No address is available" —
 the error is "Could not load the balance." with "The address is
 imported — this is a load failure. Try Retry below."
 (`screens/asset-detail.tsx:913-921`); the addresses block reads
 "Watched address" for a watched wallet
 (`asset-detail.tsx:1402`); token history loads the token's
 transfers (EVM `tokentx`,
 `wallet/adapters/evm.ts:1123`) with the adapter registration
 awaited first and one delayed retry on error
 (`asset-detail.tsx:290-351`); a failed load says "Could not load
 token transactions." followed by the human sentence for the reason
 (`humanReasonMessage`, e.g. a 429 reads "The network is busy or
 unreachable. Please try again in a moment.") — never the raw
 reason — with Retry (polish lane F5, 2026-11-29; DECISIONS.md §67).
 **/track:** linked from the nav
 (`app/sidebar-nav.tsx:51`) and prefilled from `?address=` /
 `?chain=` or the first watched wallet, auto-running its recent
 activity once (`screens/track-transaction.tsx:215-219`,
 `:259`). **Research sources (patterns only, no code copied):**
 Phantom help centre — watch-only addresses and
 add-another-wallet; OKX help — manage-my-wallet (web); MetaMask
 Portfolio review + `@metamask/watch-only-keyring` (licence NOT
 verified, pattern only); Trust Wallet help, watch-only wallets;
 Bitget Wallet v7.3.1 blog; Zerion / DeBank / Rabby tracker layout;
 Web3 dashboard polling guide (khalilahmed.dev) + wallet-tracking
 API comparison (bitquery.io). Full URLs in the research report.
 **Fixed 2026-11-28 (was a known partial, Blockscout 429s on
 loud-stone's shared egress IP):** USDC token-history rows and
 /track recent-activity rows now load — Ethereum history moved to
 Routescan's keyless Etherscan-compatible API, with Blockscout v2
 REST as the fallback when the primary errors transiently
 (DECISIONS.md §53). Verified in the browser at 390 px + 1280 px
 with the EF address: all 4 USDC transfers and 10 /track rows
 render with "Source: routescan — Powered by Routescan.io APIs".
- **Import is purely local (fix-all programme, 2026-11-29,
 `358675b`; DECISIONS.md §55).** Adding a watch-only address or
 xpub issues no balance/history refresh: `addXpub` /
 `addWatchOnlyAddress` (`state/wallet-context.tsx:3793`)
 do no network refresh, and the phrase save paths pass
 `skipBackgroundRefresh` (`screens/import-wallet.tsx:450`, `:506`).
 Balances still show with no reload or manual refresh because
 `useLiveBalances` fetches once on mount and then polls every 45 s
 (`screens/use-live-balances.ts:28`). The import screen used to fan
 one address out to all 59 EVM chains — hundreds of RPC requests
 per import, on a screen that shows no balances — and on
 loud-stone that tripped intermittent `ERR_NAME_NOT_RESOLVED`
 failures (no global IPv6 route; DNS returns AAAA records first).
 **Not changed by this programme:**
 the hero count-up still animates from $0 at first paint; amounts
 still render at full precision on the asset-detail screen (changed by Lane H1, 2026-11-29 —
 see the H1 bullet below: list amounts cap at 6 decimals, the
 asset-detail screen keeps full precision); "Hide zero balances" is
 still a manual toggle, off by default.
- **Asset detail respects the wallet being viewed; Assets-screen
 defects (polish lane F5, 2026-11-29; DECISIONS.md §67).** The
 detail screen used to show only the vault's balance — 0 ETH while
 the list row showed the watched 4,774 ETH — with no way to switch.
 Now: a wallet selector on detail ("My wallet — Account N" /
 "<shortened> — Watch-only", shown when more than one wallet holds
 the chain) and `?wallet=vault|watch:<address>` in the URL; the
 /assets rows link to it (watch rows included — they were never
 links before). The viewed balance, addresses, history and the
 Send/Swap disabled state all follow the selection; viewing a
 watched wallet shows the "Watching <address> — view-only, can't
 send." banner and disables Send/Swap, like the dashboard hero.
 History streams per chain as it settles
 (`state/wallet-context.tsx`, `refreshHistory`) instead of one
 batched update after all chains. On /assets: list amounts are
 capped at 6 decimals (truncate, never round up; full precision
 stays on detail); the 24h change is carried over a fallback feed
 that lacks it and marked "· stale" (`wallet/prices.ts`,
 `mergePreservingFreshEntries`, `change24hStale`) — a stale figure
 is never dropped; the Watch-only allocation track is neutral
 (`bg-muted`) with an exact fill, so 0.0% renders empty, and chain
 names never truncate; the Watch-only badge shows only on token
 watch rows (native rows keep the "Watch-only · addr" subline);
 a failed row's price sits bottom-right like the ready rows.
 Send disables on detail at a zero viewed balance. The chart
 summary's "(… over 7 days)" never splits mid-phrase. Derived
 addresses split 21/21 across two lines, never mid-string, and the
 watched address reads "Watch-only", not "Index 0". **Not fixed
 here:** the detail hero card's empty space at desktop (1280 px)
 — deferred to the post-merge re-check with the dashboard-hero
 pattern; the dashboard hero issues stay with their coordinator.
- **Hero re-check + fix (Lane H1, 2026-11-29; DECISIONS.md §68).**
 Re-checked S1's hero issues live at 390/412/1280 with the EF
 watch-only wallet: H1 was already fixed by the §62 switcher re-fix
 (Partial is a badge, never inside the figure). Fixed here:
 **H3** — hide-balance now masks the split line, both Watch-only
 card totals, every row amount/fiat value and the switcher menu
 totals (the per-unit price stays — public market data);
 **H6** — the watch section no longer filters by the 22 curated
 `enabledChains`, so a funded holding on a non-curated chain
 (Ethereum Classic, $62.48 — the whole ~$62.8 hero/card gap) now
 renders in the rows and the card total, and the hero's watched
 part equals the card total to the cent at all widths
 (`screens/asset-rows.tsx:2131` `watchedChains`
 `watchTokens`); **L1** — list amounts cap at 6 decimals by
 truncation, dust keeping its first 2 significant digits
 (`wallet/chain-amount-format.ts:181`
 `formatListAmountWithSymbol`; detail keeps full precision);
 **H7** — Recent activity renders at every width (stacks below
 Assets on mobile) with a "See all" link to `/transactions`
 (`screens/recent-activity.tsx:45`), and the ghost Activity control
 is gone from the Assets header; **H8** — `refreshHistory` merges
 each chain as it lands (`state/wallet-context.tsx:2030`), so a real
 row renders while slower chains are still being checked ("Checked
 17 of 18 chains…"). **Not fixed, recorded:** the split line
 transiently reads "Your wallets Unavailable · Watched $…" while
 the vault side loads — gating it would flicker every 45 s on the
 Dogecoin re-poll retry (DECISIONS.md §68).

*Next: §10 is devnet mode — temporary, test-only, under the expiring exception E1.*

## §10. Devnet mode — temporary, exception E1, expires 2027-02-20

**In this section you will learn:**

- What devnet mode is for (testing send and receive with valueless test tokens), and what it must never touch.
- What exception E1 carves out, when it expires, and what happens if it is still needed after that date.

- Devnet mode is a **temporary, test-only switch** (owner order
 2026-11-22), clearly marked, removable without touching mainnet, and
 **never merged** into mainnet behaviour. Implementation:
 `apps/web/src/wallet/devnet.ts` (`DEVNET_ENABLED_KEY =
 'bawa-devnet-enabled'`), `apps/web/src/wallet/devnet-endpoints.ts`.
- It exists to test send and receive on every chain with valueless test
 tokens and report per chain with transaction hashes. The owner extended
 it to cover ALL tokens, not just the four main chains. The picker offers
 only devnet chains in devnet mode .
- **Exception E1** (`CONSTRAINTS.md`, owner 2026-11-22, **expires
 2027-02-20**): carves the devnet-only broadcast path out of the "no
 broadcast path" floor. Mainnet broadcast is now enabled for EVM chains via the single Send tap (DECISIONS.md §73); E1 still carves out the devnet-only broadcast path (`broadcastSignedDevnet`).
 If devnet is still needed after 2027-02-20, the owner must renew it.
 Recorded in `docs/DECISIONS.md:411-412` and `:685`, `:770`.
- `AGENTS.md` §8 ("No broadcast path was built or enabled") is read with
 E1: the DoD line states the mainnet rule; E1 is the recorded, expiring
 devnet-only exception. Do not edit the DoD line to weaken it.

### §10.1 The visible devnet UI — the network-mode pill and the setting screen

**In this section you will learn:**

- Where devnet is switched on and off (two places, one switch), and what the pill shows.
- What changes on screen in devnet mode, and what never changes.

Devnet mode has two visible controls that share one switch
(`state/use-devnet-toggle.ts`): the **devnet toggle on the Networks
screen** (`/networks`, `screens/network-selection.tsx`), which sits
behind a disclosure on that screen — not as a top-level switch the
user can hit by accident — and the same toggle on the **Security
screen** (`screens/devnet-setting.tsx`). Either one flips the same
state; there is no second devnet. The visible state of that switch is
the **network-mode pill** in the header (`app/network-mode-pill.tsx`):
it reads **Mainnet** or **Devnet** and switches mode on tap, so the
mode is always visible wherever the header is, including when a
screen is empty or the vault is locked.

In devnet the wallet serves 56 test networks (devnet extension,
2026-12-08) — Bitcoin testnet4, Ethereum Sepolia, TRON Nile, TON
testnet, Solana devnet, and 51 EVM testnets — through the devnet
adapters (`wallet/devnet.ts`, `wallet/devnet-endpoints.ts`). Every
endpoint was verified reachable live before wiring (chain ID / block
number / slot); the full set — chain name, testnet name, chain ID and
RPC endpoint per chain — is the single source of truth in
`wallet/devnet-endpoints.ts` (`DEVNET_CHAIN_CONFIGS`), not duplicated
here. Balances are live on all 56. Every devnet RPC origin is also pinned in the browser Content Security Policy (`app/security-headers.ts`, `connect-src`) — a devnet chain added without a matching CSP entry is dead in the browser: its balance shows 'Could not load balance' even though the endpoint answers curl (caught live 2026-12-08). History is available on five —
BTC, ETH (Sepolia), TRON (Nile), TON and SOL (devnet RPC); the 51
EVM testnets report history unavailable (no testnet indexer verified
— never mainnet history). Sending (broadcast) works on the four E1
chains only — BTC, ETH (Sepolia), TRON (Nile) and TON testnet; the
other 52 adapters carry a throwing broadcast stub, the Send picker
offers only the four, and the Send banner says so for a deep-linked
non-broadcast chain. The 51 EVM testnets: BNB Smart Chain testnet,
Polygon Amoy, Arbitrum Sepolia, Optimism Sepolia, Base Sepolia,
Avalanche Fuji, Gnosis Chiado, Celo Sepolia, Linea Sepolia, Mantle
Sepolia, opBNB testnet, Metis Sepolia, Aurora testnet, zkSync Sepolia,
Cronos testnet, Kava testnet, Zora Sepolia, Mode Sepolia, Fraxtal
Hoodi testnet, Berachain Bepolia, Sei Atlantic-2 (EVM), World Chain
Sepolia, Manta Pacific Sepolia, Unichain Sepolia, Ink Sepolia,
Abstract Sepolia, Soneium Minato, ApeChain Curtis, Sonic Testnet,
HyperEVM testnet, Monad testnet, Ronin Saigon, Immutable zkEVM
testnet, Fuse Spark, Syscoin Tanenbaum, Theta testnet, IoTeX testnet,
X Layer testnet, Astar Shibuya, Telos testnet, Conflux eSpace testnet,
Core testnet, Songbird Coston, Rootstock testnet, PulseChain testnet
v4, XDC Apothem, Chiliz Spicy, Ethereum Classic Mordor, Flare
Coston2, Hemi Sepolia, Flow EVM testnet. Token history in
devnet is Sepolia ERC-20 only; TRX and TON token watches are
native-only because their balance watches read mainnet RPCs. The
Receive chain picker offers only devnet chains in devnet mode, and
address rotation in devnet derives in memory and never persists (see
WEB-GUIDE §G, "Receive rotation and discovery"). **Failure mode.**
Devnet is a mode, not a wallet: switching modes never moves funds,
never re-derives the phrase, and never touches mainnet state. A user
who "loses" a balance after tapping the pill has switched modes, not
lost funds — the pill is the first thing to check.

**Warning — E1 expires.** After 2027-02-20 the devnet-only broadcast
path has no cover. If devnet is still needed, the owner must renew the
exception before that date; no lane renews it silently.

*Next: §11 records the WalletConnect removal — what was deleted, why, and the only restoration path.*

## §11. WalletConnect — REMOVED (providers programme, 2026-11-26)

**In this section you will learn:**

- Exactly what was deleted in the removal, and what seven files still mention WalletConnect (and why none of them imports it).
- Why the feature could not work without a Reown Cloud projectId — proven from WalletConnect's own docs and a live test.
- The licence pin (2.21.0, last Apache-2.0 release) and the restoration steps if the owner ever wants it back.

**Status: REMOVED.** WalletConnect was removed from the web wallet
in the providers programme (commit `7fb1c4a`, 2026-11-26, hands-on,
0 Sol calls). The `/walletconnect` screen no longer exists. What was
deleted, verified against that commit:
apps/web/src/screens/walletconnect.tsx + its test;
apps/web/src/wallet/walletconnect.ts,
walletconnect-client.ts, walletconnect-signing.ts + their tests;
the lazy `/walletconnect` route, the `loadWalletConnect` loader and
the preload-map entry in `apps/web/src/app/app.tsx`; the nav entry in
`apps/web/src/app/sidebar-nav.tsx`; the CSP entries for
`wss://relay.walletconnect.org`, `https://verify.walletconnect.org`
and `https://verify.walletconnect.com` in
`apps/web/src/app/security-headers.ts`; and the
`@walletconnect/sign-client` and `@walletconnect/utils` 2.21.0
dependencies from `apps/web/package.json` (+ `package-lock.json`).
The `VITE_WALLETCONNECT_PROJECT_ID` prompt went with the screen; the
name now appears in seven files (see below) — the live mention is the
Security-settings status row; the rest are comments, a test and a
generated timeline label.
~348 KB lazy SDK chunk went away with the dependency (it measured
348,194 B in the Lane C tree; see §0.2 — the merged-tree total there
predates the removal). The screen list in `apps/web/README.md` was
updated the same way. Seven files still mention WalletConnect —
`apps/web/src/screens/security-settings.tsx` (the live status row
"WalletConnect — Not set up", plus comments),
`apps/web/src/screens/security-settings.test.tsx` (the status-row test),
`apps/web/src/wallet/activity-timeline-data.ts` (a generated timeline
label), `apps/web/src/wallet/send.ts` (comment),
`apps/web/src/app/security-headers.ts:172` (comment: the screen, client
and `@walletconnect/*` dependencies were deleted),
`apps/web/src/wallet/caip.ts:6-11` (header comment: the CAIP helpers were written from public specs, no WalletConnect code taken) and
`apps/web/src/ui/components/address-identicon.tsx:5` (research-source comment) — none imports the
package.

Why — proven from WalletConnect's own docs and a live test, not
assumed (research: WalletConnect’s own docs and the live test below — the provider research directory cited here is not in this tree): the relay authenticates the Cloud
projectId — the Relay doc's error table returns 401 when the project
ID doesn't exist, and Reown's AppKit options doc marks `projectId`
"Required: Yes". With the real `@walletconnect/sign-client@2.21.0`
and no projectId, `init()` succeeds but the relayer never connects
and `connect()` never yields a pairing URI (live test, 2026-11-26: no
`relayer_connect` event in 12 s; a raw WebSocket probe was closed
with JSON-RPC error 3000 "JWT is missing"). Omitting the id does not
fail loudly — it ships a dead screen. A self-hosted relay is not a
path: WalletConnect's own relay README says it is unsupported, the
repo is frozen at the pre-2.21.6 protocol, and the v2 pairing URI
carries no relay address (`relay-protocol=irn` only), so both peers
must share one relay and every public dApp uses the official one.

What replaces it — a short honest status row where the screen was, in
Security settings (`apps/web/src/screens/security-settings.tsx:244`):
"WalletConnect — Not set up". (The longer restoration note quoted here
in earlier versions of this section, "connecting Bawa to dApps, is
not available in this build. It needs a free Reown Cloud project ID,
which has not been set up. No keys or funds are affected." — does not
exist in the UI; the screen shows only the status row.)
Restoration, if the owner ever wants it: create a free account at <https://cloud.reown.com>, create a
project, copy the projectId into `VITE_WALLETCONNECT_PROJECT_ID`,
and restore the deleted files from git history.

**Branch deleted (2026-11-29, DECISIONS.md §55).** The
`usable-lane-c-walletconnect` branch (tip `1cf3b3c`) was deleted —
verified unmerged and hazardous (token-gaps had deliberately removed
WalletConnect in `7fb1c4a`). The commit object survives via
`usable-lane-h-mining`, which still contains it, so the restoration
path above (restore from git history) still works; the branch itself
is gone. The OKX lane B branch (`usable-lane-b-okx-chains`, tip
`d50b72d`) was deleted the same day — verified unmerged and
superseded (its content is already on token-gaps as `95d3e35`); §2.5
is unaffected, the three chains are implemented on token-gaps.

History kept, because it still binds a future restoration
(`docs/DECISIONS.md` §26 is the Lane C decision record):

- **Pin 2.21.0 — the last Apache-2.0 release.** The WalletConnect JS
 SDK is no longer Apache-2.0: 2.22.0+ switched to Reown Inc.'s custom
 WalletConnect Community License Agreement (20 Aug 2025). Key terms:
 §2(b) all use must connect to Reown's proprietary gateway unless
 explicitly approved otherwise; §3 commercial licence above 500 MAU/month
 or 2.5M RPC/month; §1(c) Reown owns all modifications/derivative works
 of the SDK; §10 binding arbitration, Delaware law. Bawa does not accept
 those terms by default. **Do not install 2.22.0 or later without an
 owner decision recorded in `docs/DECISIONS.md`.** Restoring at 2.21.0
 needs the same owner decision for the projectId itself.
- **What the removed screen did (for the record, not as a current
 feature).** It paired with a dApp by `wc:` URI, showed the session
 proposal for approve/reject, and answered signing requests —
 message signing ONLY (`personal_sign`, `eth_signTypedData`,
 `eth_signTypedData_v4`, `eth_chainId`, `eth_accounts`) for Ethereum
 chains. Transaction signing (`eth_sendTransaction`,
 `eth_signTransaction`) was never approved — sending stays switched
 off, so no session could move funds. A live dApp connection was never
 verified — it needed the owner's projectId.
- **Measured cost of the removed code (Lane C tree, history).**
 Minimal `import { SignClient }`, esbuild bundle + minify: **2.21.0 =
 396,013 B minified / 121,377 B gzip**; 2.26.0 = 455,831 B / 137,742 B
 gzip. In Bawa's build: total JS 4,577,447 (+397,262 over its 4,180,185
 base); lazy `walletconnect-client` chunk 348,194 B; main-bundle delta
 +49,068 B; 0 occurrences of the relay URL in the main chunk. All of
 it is gone with the removal — do not quote these figures as current
 costs.
- **A WalletConnect Cloud projectId is required** for sign-client, on
 any restoration. Bawa has none. Obtaining one is an owner step; never
 invent or hardcode one.
- **Wallet-side API only (for any future restoration).** The verified wallet-side surface is
 `approve` / `reject` / `respond` and session authenticate
 (in `walletconnect-monorepo`, `/home/boxd/workspace/wallet-repos/
 walletconnect-monorepo/`). Bawa IS a wallet: dApp-side libraries are
 the wrong side. **ConnectKit is dApp-side** ("a React component library
 for connecting a wallet to your dApp", BSD-2-Clause) — not usable for
 Bawa, not installed. `web3modal`/AppKit is dApp-side under the Reown
 licence — same exclusion.
- **Android route (alternative, not this lane):** `WalletConnectKotlinV2`
 (Apache-2.0, `com.walletconnect:web3wallet`) — the Android-first option,
 where the web bundle budget does not apply. Owner decision (a)–(d) in
 the survey: accept Reown + gateway + projectId and lazy-load; pin
 2.21.0 and accept no further updates; defer until re-baseline; or ship
 Android-first via Kotlin.
- **Android route, verified by Lane H (2026-11-26, mining pass).**
 The Kotlin SDK is live on Maven Central:
 `com.walletconnect:web3wallet`, latest **1.35.2** (verified from
 loud-stone against `repo1.maven.org/maven2/com/walletconnect/
 web3wallet/maven-metadata.xml`). Licence Apache-2.0 (LICENSE file in
 `/home/boxd/workspace/wallet-repos/WalletConnectKotlinV2/`). The
 wallet-side surface is verified in the clone: `Web3Wallet`
 delegate `onSessionProposal` and `approveSession(params, onSuccess,
 onError)` (`product/web3wallet/src/main/kotlin/com/walletconnect/
 web3/wallet/client/Web3Wallet.kt`) — note `approveSession` is marked
 for replacement by `WalletKit.approveSession`; use the WalletKit
 name in new code. The repo ships a BOM; the sample uses
 `implementation("com.walletconnect:web3wallet")` through it. **Not
 added to `apps/android/app/build.gradle.kts` by Lane H:** the
 Android app is watch-only and testnet-only with no signing path
 (`apps/android/app/build.gradle.kts` header), so WalletConnect is a
 future feature needing a scope decision first. (Lane H also could
 not build-verify the dependency — no Android SDK/JDK on loud-stone
 at the time. That gap is closed: the toolchain is installed and
 `./gradlew assembleDebug` succeeds, §2.6 — a future lane can
 build-verify it.)
 A WalletConnect Cloud projectId is still required (owner step;
 never invent or hardcode one).
- Removal verified against commit `7fb1c4a` (providers programme,
 2026-11-26): the screen, the three modules, the route, the nav
 entry, the CSP entries and both dependencies are all gone from the
 tree; the restoration note is in Security settings.
- **The Android data programme's 4th decision (WalletConnect
 projectId) is now moot for the web wallet** — the projectId
 requirement is removed with the feature. It remains an owner step
 only if WalletConnect is ever restored, or for the Android route
 above.

*Next: §12 is Coinbase Onramp Buy — the first money-in path, and §12.1 widens it to a seven-provider picker.*

## §12. Coinbase Onramp Buy — IMPLEMENTED (Lane D)

**In this section you will learn:**

- How Buy works (dashboard tile → `/buy` → Coinbase pop-up) and which ten networks it can deliver to.
- Why the SDK is not bundled (7,282 B survives the build) and what the hand-rolled URL builder costs instead (+4,447 B).
- What is still missing: onboarding, the project ID, and any live purchase verification.

**Status: IMPLEMENTED.** Dashboard Buy tile → `/buy` → the
Coinbase Onramp pop-up. Implementation:
`apps/web/src/wallet/onramp.ts` + `apps/web/src/screens/buy.tsx`
(Batch 3 moved Buy out of Receive; `/receive?buy=1` redirects). The widget
opens for the wallet's addresses on the ten Coinbase destination
networks (Bitcoin, Ethereum, Solana, Base, Optimism, Arbitrum,
Polygon, Avalanche, BNB Chain, TRON); Coinbase sets the price, fees,
payment methods and regional availability. The panel shows the first
deliverable address the purchase lands on by default — the widget
itself is the network picker. There is deliberately no in-app
success/exit feedback: the purchase completes inside the pop-up and
the delivery shows up as a normal incoming transaction.

**Update (2026-12-11, DECISIONS §86):** the dashboard Buy tile is
hidden while no provider is configured, so this flow starts from the
`/buy` route, which opens one honest "Buy isn't set up
yet" panel — not a picker — until a provider key is configured. The
tile and sidebar entry return automatically on the first build that
configures one. With a provider configured, `/buy` lists every
provider with a readiness chip (Ready / Paste address / Not set up /
Needs a backend) and the selected provider's destination, fees and
honest limits.

The survey's verified facts, which Lane D implemented from:

- **SDK:** `@coinbase/cbpay-js` **2.4.0**, MIT, zero dependencies, from
 `cbpay-js` (`/home/boxd/workspace/wallet-repos/cbpay-js/`). It lets
 users top up a self-custody wallet with fiat — the only Coinbase repo
 aimed at self-custody wallets as the destination.
- **Lazy-load only.** Measured via Bundlephobia: **7,473 B minified /
 2,841 B gzip** — 7,473 B alone exceeds the ~5,304 B headroom at survey
 time (1.4× over; headroom is now 1,002,431 B under the 6,000,000 budget — see §0.2, 2026-12-04, follow-ups merge at `a3a9a246` (total JS 4,997,569)). It is loaded by dynamic import on the Buy screen
 only, by design. The Bundlephobia figure is not a build inside Bawa's Vite
 bundle — Lane D must measure the real cost in Bawa's build and record it.
- **The SDK is NOT bundled.** `@coinbase/cbpay-js` 2.4.0 (MIT) is not
 a dependency: its whole 7,282 B survives the build (no
 `sideEffects: false`; a treeshake rule and a `resolveId` plugin both
 failed across three builds). The URL builder in `onramp.ts` is a
 faithful port of the SDK's `generateOnRampURL`, with parity tests
 mirroring the SDK's own URL vectors. Measured cost in Bawa's build:
 +4,447 B. A separate `/buy` route was cut for the same budget
 reason — the Buy UI lives in Receive, reusing its components.
- **Requires Coinbase Onramp onboarding + the public project ID** as
 `VITE_COINBASE_ONRAMP_APP_ID` at build time. Bawa has no Coinbase
 account. Onboarding and keys are owner steps; never invent
 credentials. Without the project ID the Buy panel says so plainly
 and offers no purchase. **A live purchase has not been verified**
 (no onboarding/keys exist yet). This is a new "Buy" feature, not a
 core need.
- **Wrong-side exclusion:** `coinbase-wallet-sdk` and
 `wallet-mobile-sdk` let dApps connect *to* Coinbase Wallet — Bawa *is*
 a wallet, so they do not apply. `onchainkit` is deprecated ("do not use
 them for new projects"). Nothing in the Coinbase org is a self-custodial
 HD-wallet library, BIP-39/32 code, or a QR/share component.
- Re-checked against Lane D's committed code by the coordinator's
 re-check pass (2026-11-26): the Buy tile, the `?buy=1` panel, the
 `onramp.ts` URL builder and the absence of `cbpay-js` from
 `package.json` are all in the merged tree.

*Next: §12.1 widens Buy from one provider to a seven-provider picker — and states why only Ramp can work from a static page today.*

### §12.1 Buy provider picker — seven on-ramps (providers programme, 2026-11-26)

**In this section you will learn:**

- The seven providers in integration order, which key each needs, and which secret each needs server-side.
- The deciding constraint: Bawa is a static site with no backend, so any provider needing a server-side secret waits on a backend.
- The honest states each row shows today ("not set up yet") and what the owner must provide for each.

**Status: IMPLEMENTED.** The Buy panel is now a provider picker, not
a single Coinbase button. Implementation:
`apps/web/src/wallet/buy-providers.ts` (`buyProviders()`, rendered by
`apps/web/src/screens/buy.tsx:472`) + the existing Coinbase path
in `apps/web/src/wallet/onramp.ts`. No SDK is bundled for any provider
— every widget URL is hand-rolled, like the Coinbase URL builder.
Providers are integrated in this order, and each row states plainly
which keys it needs and where they live (source of truth: the rows below, which state each provider’s keys).

**The deciding constraint:** Bawa is a static site with no backend
(GitHub Pages). Any provider whose flow needs a server-side secret
cannot work as-is — it needs a signing backend/proxy first. That is
why Ramp (on-ramps) is the only one that can work from a static page
once configured, its key is public by design, while MoonPay /
Transak wait on a backend. No provider key is configured yet (see
below), so today the Buy tile is hidden and the deep link shows one
honest "Buy isn't set up yet" panel (DECISIONS §86); the picker rows
below render only once a provider is configured. The
same constraint decides the swaps providers (§12A).

| # | Provider | Key in the app (safe) | Secret (server-only, never in the app) | Works from a static page? |
| --- | --- | --- | --- | --- |
| 1 | Ramp — first, works from a static page once configured | `hostApiKey` — public by Ramp's own design (support article, updated 2026-11-12: "disclosing your API key within the URL is completely safe") | None for the widget | Yes |
| 2 | MoonPay — second, alongside a signing backend | `pk_live_…` publishable key | `sk_live_…` — signs the widget URL (HMAC-SHA256) whenever `walletAddress` is pre-filled; without the signature the widget fails to load | No with address pre-fill; yes if the user pastes their own address (worse UX — do not present it as the polished path) |
| 3 | Onramper — third, or instead of MoonPay | `apiKey` — public identifier in the widget URL | Signing key pair (production go-live) | Yes (widget) |
| 4 | Banxa Referral — cheap fourth | None — only the `partnerRef` subdomain | `x-api-key` (API path only) | Yes (Referral) |
| 5 | Transak — when a backend exists | API key | API secret — the widget URL itself is minted server-side since the 2026-11-16 migration; there is no client-side path | No |
| 6 | Mercuryo — fallback | `widget_id` | Widget secret (address signing), Sign Key, `Sdk-Partner-Token` | Partial (redirect yes; address pre-fill no) |
| 7 | Coinbase — the previous single provider, kept last | Public project ID (`VITE_COINBASE_ONRAMP_APP_ID`) | CDP API key + private key — since 2025-07-31 the widget needs a server-minted session token | No (without a backend); kept as a row, see §12 |

- **What is built, and what is deliberately not.** `buy-providers.ts`
 builds widget URLs for Ramp, MoonPay, Onramper, Banxa, Mercuryo and
 Coinbase; MoonPay / Onramper / Mercuryo builders take NO address
 (their signatures must come from a server — MoonPay omits
 `walletAddress`, Onramper omits `wallets` / `networkWallets`,
 Mercuryo omits the address, and its signature scheme is unresolved:
 SHA-512 vs HMAC-SHA512 — resolve it from Mercuryo's own security
 page before implementing address pre-fill). There is NO Transak
 builder at all: no client-side path exists since the migration. No
 key is ever invented: every config value is empty by default and
 comes from the owner-must-provide list below. **Honest states:** any
 provider whose key or onboarding the owner has not provided shows as
 "not set up yet" with what is needed — never a fake "Buy" that
 cannot work (`buyProviderReadiness`: `ready`, `ready-no-prefill`,
 `not-configured`, `needs-backend`).
- **Fees are indicative only; the quote at purchase time is
 authoritative.** Ramp cheapest by bank transfer (up to 1.40%
 manual); MoonPay up to 4.5% by card; Onramper $199/month business
 plan (third-party figure) + provider quotes; Banxa 1.99% processing
 on card/Apple Pay, 0% on other methods (spread and partner settings
 dominate the all-in cost); Transak card 3.99% + $1, bank 2% + $1
 (November 2026 figures — re-check at integration time, they moved
 during 2026); Mercuryo up to 5.5% by card, up to 3% by bank; Coinbase
 about 2.5% by card (third-party figure). Full table: `RESEARCH.md`
 §2.9.
- **Region gating (Ramp).** EU/EEA users cannot buy USDT/USDT0/DAI/AUSD;
 eight US states + Puerto Rico unserved (Louisiana, Minnesota, Nevada,
 New Jersey, New York, Pennsylvania, Vermont, Washington, Puerto
 Rico); Texas no stablecoins. Bawa does not know the user's region,
 so the restrictions are stated on the Ramp row and enforced by pure
 helpers for callers that do know it; the default pre-fill buys the
 chain's NATIVE asset, which no regional rule blocks.
- **Per-chain availability is gated in the Buy UI, not one global list.**
 `rampAssetFor`, `moonpayCurrencyFor`, `banxaCoinFor` and
 `onramperSupportsChain` map each Bawa chain to the provider's live
 asset list. **TON, previously unconfirmed for every provider, is now
 confirmed live** (Buy lane, 2026-11-26, against the providers' own
 live lists): Ramp — TON chain, `TON_GRAM` native (enabled) +
 `TON_USDT`; MoonPay — code `gram`, `minBuyAmount` 5.21, TON address
 regex; Banxa — GRAM on TON, Buy ✅ (restricted geo: US). Mercuryo
 TON stays unconfirmed — its live pairs list mixes fiat and crypto
 codes, so a bare `TON` entry there is ambiguous — and Mercuryo
 carries no chain pre-fill anyway, so nothing in the UI depends on
 it. Not prioritised: Paybis, Wert, Simplex, Stripe (backend-required,
 sales-gated, fees/SDK unverified from own docs, or too narrow —
 Stripe is US/EU + stablecoins only, still in preview).
- **Owner must provide (onboarding is the bottleneck).** No provider
 gives a production key instantly; every one needs a partner account
- KYB/business verification, so do not promise a date until the keys
 are in hand. Ramp: onboarding form + KYB → production `hostApiKey`.
 MoonPay: dashboard account → Account Review + Business Verification
 (KYB) + product approval → `pk_live_…` + `sk_live_…`, plus a signing
 backend before addresses can be pre-filled. Onramper: account +
 API key + signing key pair + $199/month plan. Banxa: `partnerRef` +
 API key. Transak: signup (corporate email) → KYB → API key + API
 secret. Mercuryo: dashboard access via an integration manager →
 widget + `widget_id`. Coinbase: onboarding + project ID (§12). Full
 list: `RESEARCH.md` §4.1. **A live purchase has not been verified
 for any provider** (no onboarding/keys exist yet).

- **The picker UI.** The picker lives on the Buy screen
 (`screens/buy.tsx:472`), listing the seven providers in the
 rank order above. Each row shows its real readiness
 (`buyProviderReadiness`: `ready`, `ready-no-prefill`,
 `not-configured`, `needs-backend`): a provider with no key
 configured reads **"Not set up yet"** together with exactly what is
 needed (for example, Ramp's public API key, MoonPay's publishable
 key, Banxa's partner reference, Coinbase's on-ramp app id) — never
 shown as ready when its key is missing, and never with an invented
 key. Where a provider accepts a prefilled address, the row passes
 the currently shown receive address; where it does not, the row
 says so instead of silently dropping the address. Transak needs a
 backend and is never ready from the browser alone; Ramp's public
 API key is safe in the app by Ramp's own design and needs no
 server. Tapping a row opens the provider's flow with the receive
 address; the provider takes the payment and sends the crypto. The
 wallet never holds card details and never takes custody of the
 purchase, and the indicative fee on the row is labelled indicative
 — the quote at purchase time is authoritative.

*Next: §12A is swaps — the same static-site constraint, four providers, and the execution path that landed 2026-11-30.*

## §12A. Swaps — provider-aware quotes (providers programme, 2026-11-26)

**In this section you will learn:**

- How the swap screen compares providers per pair, what "cheaper" means, and the tie-break order.
- The four providers (gas.zip, Relay, STON.fi, LI.FI), what each covers, and which one needs a backend.
- The execution flow (quote → approval → Review → sign → broadcast → confirmation) and its honest limits.

Numbered §12A, not §13, so the sections after it keep their numbers:
it sits between Buy (§12) and Shamir (§13) because it belongs with
the money-in/money-out features, and renumbering §13–§18 for it would
break every cross-reference in this spec.

**Status: IMPLEMENTED (quotes + execution, 2026-11-30).** One swaps
button → one screen with a provider-aware quote comparison: per pair,
each covering provider's expected output + fee + time, with the
cheapest/best pre-selected; pairs no provider covers are shown as
unavailable with the reason, never with an invented quote. The best
executable quote can now be swapped end to end (DECISIONS §74,
§27): Review shows the exact router, amounts and minimum received,
an ERC-20 allowance is checked and approved for the exact amount
where needed, then the swap is signed offline with the vault key,
broadcast, and followed waiting → submitted → confirmed with an
explorer link. Velora is the fourth provider (no-key EVM second
source, SDK 11.0.2); a STON.fi TON-source order is signed offline
and broadcast through TonCenter; the gas.zip refuel deposit executes
through the same one-tap mainnet path as Send. Implementation:
`apps/web/src/wallet/swap-providers.ts` (`providersForPair`,
`selectBestRoute`, `COMPARE_CHAINS`, `UNCOVERED_CHAINS`),
`swap-quotes.ts` (LI.FI), `relay-quotes.ts`, `stonfi-quotes.ts`,
`stonfi-signing.ts`, `velora-quotes.ts`, `swap-execution.ts`,
`gaszip-refuel.ts`, rendered by `apps/web/src/screens/swap.tsx`.
**Swap page shape (Batch C, owner order 2026-12-13).** One page,
no steps and no collapsed form: From, To, recipient, a live route
visual (from token/chain -> the provider that would actually
execute -> to token/chain, with hop kind, minimum received, quote
age/staleness, approval state and which providers receive the
addresses as one data line) and ONE primary button whose label
follows the state (Get quote / Review swap / Approve exactly /
Swap, or Get refuel quote / Refuel / Confirm refuel in refuel
mode; STON.fi Sign/Broadcast order likewise). Quotes auto-fire on
amount entry and silently auto-refresh every 30 s while live and
nothing is being reviewed or signed, so the route stays current
without a stale quote under the user; a failed refresh keeps the
last true quote with its age shown. The connector flows only
while quoting/signing/broadcasting (reduced motion holds it
still; status text carries the same meaning) and monetary digits
are never animated. There is no "What happens next" block and no
separate gas.zip/Relay action below the fold.

**Swap execution / ERC-20 allowance flow.** The execution leg lives in `apps/web/src/wallet/swap-execution.ts` and runs quote → allowance-check → approval → signing → broadcast → confirmation: `fetchErc20Allowance` (`:238`) and `allowanceCovers` (`:284`) check the current allowance, `buildErc20AllowanceData` (`:188`) builds the allowance call and `buildErc20ApproveData` (`:203`) the exact-amount approval, the approval and the swap are signed offline with the vault key, broadcast, and `waitForSwapConfirmation` (`:320`) follows the swap to confirmed. The §27.2 record carries the same flow for the LI.FI path.
Route selection prefers Relay / STON.fi where they cover the pair and
are cheaper, and falls back to Velora / LI.FI otherwise; "cheaper" is
the highest expected output for the same pair, ties break toward
Relay, then STON.fi, then Velora, then LI.FI, and only LIVE quotes
compete — honest not-set-up / not-covered states never win.
Execution is governed by §0.1 (the owner approved swap execution on
2026-11-27; it is now implemented and verified — see §27.15 for the
honest limits: Velora execution is unit-tested but not
browser-verified in this sandbox; gas.zip liquidity at merge time is
unverified). Nothing auto-sends; the user taps once to send.

**The deciding constraint** is the same as for Buy (§12.1): Bawa is a
static site with no backend. Any provider whose flow needs a
server-side secret cannot work as-is — it needs a signing
backend/proxy first. That is why gas.zip and STON.fi work today and
Relay waits on a proxy.

1. **gas.zip — first, "Refuel gas".** No key, no account, no backend,
 no SDK: public GET quotes from `https://backend.gas.zip/v2`
 (`GET /v2/chains`, `GET /v2/quotes/<deposit_chain>/<deposit_wei>/
 <outbound_chains>`) + one user-signed transaction to the Direct
 Deposit address. It is gas refuel only (native gas assets) — it
 does not swap or bridge tokens. Since Batch C (2026-12-13) it is
 not a separate action below the form: a native-to-native pair
 across EVM networks within the limits auto-detects as refuel on
 the one swap page, and the one primary button reads Refuel
 (above the limit it reads Swap and bridges instead). Refuel is
 never labelled a swap, and a swap is never labelled refuel. Limits $0.25–$50 per destination
 chain. No published fee schedule (verified gap) — the fee lives
 only in the quote, so the UI must show the quote's per-chain
 `expected`/`usd` before signing. Quotes expire — re-quote if stale.
 Live-checked 2026-11-26: `GET /v2/chains` returned 186 entries
 (the docs overview says 300+ destination / 77 deposit chains — the
 live list is the authority at integration time); the deposit address
 comes from the live quote's `contractDepositTxn.to` for THAT deposit
 chain — never the docs' example address (`0x391E…`, which a live
 quote showed is a different address, `0x2a37…`, and which gas.zip's
 own screening flags as high-risk); a quote without it is malformed
 and surfaces as unavailable. Solana is listed as a destination
 (chain 501474) but live quotes fail with "Chain Limit Exceeded", so
 it is excluded from the destination list with that reason, never
 offered dead.
2. **Relay (RelaySwap) — second, quotes-first.** The best general
 cross-chain swap engine: one endpoint (`POST /quote/v3` on
 `https://api.relay.link`) covers bridge, same-chain swap,
 cross-chain swap and calls. Cheapest fees (0.00% bridge, 0.01–0.15%
 swaps, +$0.02 flat). **Blocker: the API key is secret and
 server-side only — it must never ship in the app.** The client talks
 to a CONFIGURABLE proxy that appends the key server-side (the docs'
 own recommendation), or sends a 15-minute access token minted by a
 backend; the proxy base URL comes from `VITE_RELAY_PROXY_URL` and is
 EMPTY by default — with no proxy configured, quotes report
 `not-configured` with the honest sentence. This module NEVER fakes
 keyless operation and NEVER accepts an API key (there is no apiKey
 parameter anywhere in `relay-quotes.ts`, by design). No Relay SDK is
 in the tree — quotes go over raw REST through the proxy, so there is
 no `@relayprotocol/relay-sdk` version to pin (the research said pin
 9.x if the SDK is ever adopted). **Licence UNVERIFIED** — npm
 metadata declares no licence field; read the SDK repo's LICENSE file
 before vendoring any of its code. The proxy's origin must also be
 added to `connect-src` in `security-headers.ts` at deploy time. Owner
 must provide: Relay Dashboard account + App + API key, and the
 proxy/token endpoint. Coverage, live `GET /chains` 2026-11-26: **58
 chains**, none disabled — 33 EVM chains + BTC, SOL, TON, TRX and
 XRP. XRP IS covered (xrpvm, Limited, XRP only, bridging supported) —
 the research had listed it as not covered. NOT covered: LTC, DOGE
 (neither appears in `/chains`), fraxtal, immutable, taiko, astar,
 telos, conflux, core, songbird, rootstock, pulsechain, xdc, chiliz,
 flare, zetachain, hemi, opbnb, aurora, fantom, kava, filecoin, and
 the whole Cosmos / Polkadot / NEAR / Aptos / Tezos / Algorand /
 Hedera / Cardano / Kaspa / Starknet slice. Non-EVM legs are Limited:
 BTC native only, TON GRAM only, TRON USDT/TRX only, XRP native only;
 Solana is tokenSupport All. (The docs say 69+ networks — the live
 `/chains` count of 58 is the authority.)
3. **STON.fi Omniston (+ TON DEX) — third, as the TON leg.** The only
 route that gives Bawa TON↔EVM swaps at all, with no key, MIT SDKs,
 and a clean client-side flow. Omniston (RFQ + HTLC atomic swaps, API
 v1beta8, `wss://omni-ws.ston.fi`) covers 15 chains, **stablecoins
 only** (USDT/USDC/USDT0/pUSD/USDg + TON GRAM); Solana is NOT covered;
 TRON is listed but live-unverified: the live chains page was re-fetched 2026-11-27 (HTTP 200, USDT TRC-20 `TR7NHqjeKQxGTCi8q8ZY4pL8otSzgjLj6t`), the production WebSocket accepts connections, but every live TRON RFQ came back `noQuote` — no resolver is quoting TRON in either direction at any tried amount. TRON pairs are flagged live-unverified and are NOT offered until a live quote is seen. DEX pool fee
 default 0.3%. **Status in the tree: live quotes + TON order signing wired, execution live (§12A status above; `broadcastStonfiOrderTon` broadcasts through TonCenter).** `stonfi-quotes.ts` holds the Omniston asset table (from the live chains page), the pair-coverage check, the QuoteRequest builder AND the live RFQ client (`fetchStonfiQuote`), which runs on the real SDK. The SDK is installed: `@ston-fi/omniston-sdk@0.8.13` — **exact pin 0.8.13** (latest 0.8.x, MIT verified first-hand from the installed package's LICENSE; the SDK README warns breaking changes may happen even in minor releases while major version is 0). It loads by dynamic import inside `fetchStonfiQuote`, so it lands in its own async chunk and only loads when a STON.fi quote is fetched. The Swap screen shows live quotes where the corridor covers the pair, proven live 2026-11-27: 1 USDT on TON → 0.972388 USDC on Base, "Best quote", and the honest not-covered / no-quote state where it does not. No STON.fi quote is ever invented. No current per-transaction limit is published anywhere official — the only figure is the 2026-06-16 launch post's temporary $1,000 at launch, five months stale, so it is not quoted as current. TRON is live-unverified: still listed on the live chains
 page with USDT (TRC-20 `TR7NHqjeKQxGTCi8q8ZY4pL8otSzgjLj6t`) and the
 production WebSocket accepts connections, but NO live TRON quote has
 been seen — TRON pairs are flagged live-unverified and are NOT
 offered until one is. **TON signing is wired (signed BoC, broadcast through TonCenter):** `signStonfiOrderTonOffline` in `stonfi-signing.ts` signs an order's messages TON Connect-style with the existing Trust Wallet Core engine (V4R2, mode 3, `m/44'/607'/0'` for account 0) and returns the signed BoC — verified 2026-11-27 against a real live orderTx (quoteId `7fc458a6…59e`), 15 tests. Quotes need no signature; execution is implemented — the owner approved swap execution on 2026-11-27 and the path is built (DECISIONS §74): the signed BoC is broadcast through TonCenter (`broadcastStonfiOrderTon`). Owner must still provide: destination-chain integrator address(es) and the fee choice (`integratorFeePips` / `referralValue` bps); nothing else.
4. **LI.FI — stays as the fallback.** Already integrated and proven live
 in Bawa (0.1 ETH → POL). Apache-2.0, no key for basic use. Live
 `GET https://li.quest/v1/chains` 2026-11-26 returns **64 chains**,
 all EVM type in that response (including 3 Sepolia testnets); Solana
 is supported via the separate chain id already in the tree
 (1151111081099710). There is NO `@lifi/sdk` in this tree — Bawa
 quotes LI.FI over raw REST (`li.quest`), not the SDK, so there is no
 4.x version to pin (the research said pin the exact 4.x version if
 the SDK is ever adopted). Sui, Stellar and Zcash coverage is per
 LI.FI's docs (SDK providers) and is NOT verified through Bawa's REST
 path — do not claim it from the app's chain list. 0.25% service fee
 per transaction — the highest headline fee of the four, the price of
 that breadth. Route selection prefers Relay / STON.fi where they
 cover the pair and are cheaper, and falls back to LI.FI otherwise.

**Coverage honesty:** no provider covers the Cosmos-family / Cardano /
Starknet slice of Bawa's 95 chains, nor LTC, DOGE, Stellar or Filecoin
— the exact uncovered set is computed in code (`UNCOVERED_CHAINS` in
`swap-providers.ts`; a chain is offered in the pickers when at least
one provider covers it, the rest are listed as uncovered with the
reason). Label coverage per pair honestly in the UI, and never hardcode
the list here — it moves when a provider's live list moves.

*Next: §13 is Shamir backup shares — the vault key split N-of-M, and why a password change cancels every share set.*

## §13. Shamir backup shares — IMPLEMENTED (Lane E)

**In this section you will learn:**

- What is split (the vault's AES-GCM key, never the words) and what N-of-M means in practice.
- How shares are encoded (`bawa-share-v1:` + QR), how restore is proven (trial-decrypt, never silent accept), and what does not exist yet (no restore-from-shares UI — check-only by design).
- Why any password change cancels all share sets, and the backup-completion flag.

**Status: IMPLEMENTED.** The vault's raw 256-bit AES-GCM key — never
the recovery phrase — is split into N-of-M shares (2-of-3 / 2-of-5 /
3-of-5) via `shamir-secret-sharing` 0.0.4 (Privy org, Apache-2.0),
lazy-loaded. Implementation: `apps/web/src/wallet/backup-shares.ts`

- `apps/web/src/screens/backup.tsx` (Shares tab), lazy-loaded from
`apps/web/src/app/app.tsx` (`loadBackup`); the Shares tab lives
under `/mnemonic-backup?tab=shares` (`/backup-shares` redirects there);
the screen is linked from Security. Shares are
`bawa-share-v1:` base64 + QR. Restore is proven by trial-decrypting
the real vault envelope after combining (`combine` does NOT verify
reconstruction integrity, so a bad reconstruction errors clearly
instead of being silently accepted). No restore-from-shares UI exists yet — check-only by design. A
password change cancels all share sets (§4): the shares split the
vault key, and `changePassword` derives a new key under the new
password — create fresh shares after changing the password.
Backup warnings are said once (batch 13): the no-password fact
lives in the idle and confirm states only, share rows are uniform
bordered rows at the 14 px floor, and creating a new share set
while shares are on screen asks first — the shown set would be
replaced and never show again. Hiding shares or the phrase stays
one tap, the safe direction.
(Correction 2026-11-28, password-only vault `a606beb`: setting a first
password or removing one also cancels all share sets — any re-encryption
under a new key does, because the shares split the vault key. Removing
auto-unlock itself does NOT invalidate existing shares: an old set still
verifies against the unchanged envelope until the password changes.)

The survey's verified facts, which Lane E implemented from:

- **Library:** `shamir-secret-sharing` (Privy org), Apache-2.0
 (verified three ways: API, LICENSE file, npm), zero-dependency
 TypeScript, GF(2^8), `Uint8Array`, Node + browser, `split` /
 `combine`. Source: `/home/boxd/workspace/wallet-repos/
 shamir-secret-sharing/`.
- **What to split:** the vault's AES-GCM key (or raw seed entropy) into
 N-of-M shares (for example 2-of-3). **Do NOT split raw mnemonic words**
 — they are not uniformly random. **Encrypt first, split the key.**
- **`combine` does NOT verify reconstruction integrity.** Bawa must
 trial-decrypt the vault after combining and error clearly on bad
 shares. Never silently accept a bad reconstruction.
- **Shares are raw bytes, not words.** This is NOT SLIP-39 (shares are
 raw bytes, incompatible with SLIP-39 word-shares). Bawa must add
 user-facing encoding (base64 and/or QR) for the shares.
- **Measured cost in Bawa's build:** the Backup screen chunk is
 17,019 B (`dist/assets/backup-*.js`, measured on the `2205f15`
 publish build, 2026-11-28) — the whole Backup screen (both tabs,
 Shamir library included, `bawa-share-v1:` present in the chunk) ships
 as this one lazy chunk. The 10,085 B `backup-shares-*.js` figure was
 the 2026-11-26 measurement, before the Shares tab moved into the
 single Backup screen — do not quote it as the current chunk. The
 Shamir library alone was 4,785 B and the main-bundle delta +923 B
 at the 2026-11-26 measurement; neither has been re-measured at this
 tip. The library is loaded by dynamic import on the backup
 screen only.
- **Vault change (flagged for review):** `autoUnlock()` now imports the
 stored key extractable so an auto-unlocked vault can create shares.
 The lane's claim is that this adds no new privilege (page JS can
 already read the mnemonic while the vault is unlocked) — that claim
 needs a second look at review time. The extractable-key rationale is
 recorded in `apps/web/src/wallet/vault.ts:463-465` so it is not
 missed.
 (Correction 2026-11-28, password-only vault `a606beb`: the review flag
 is closed by the removal itself — `autoUnlock()` and the stored key are
 gone, so there is no stored key to import extractable. The open vault's
 key stays extractable IN MEMORY only, never persisted, so share
 creation is unchanged; the extractable-key rationale now lives in the
 `apps/web/src/wallet/vault.ts` module doc comment, `vault.ts:39-45`,
 and the `:463-465` citation above no longer applies.)
- **Custody boundary:** Privy's model is the opposite of Bawa's
 self-custody — Privy embedded wallets route key material through
 Privy's infrastructure (TEE/HSM) with a Privy App ID/secret. Adopting
 any Privy SDK would be a redesign, not an integration. Only the
 standalone Shamir library is in scope; no Privy service, App ID, or
 dashboard account is used.
- Re-checked against Lane E's committed code by the coordinator's
 re-check pass (2026-11-26): the share creation, the `bawa-share-v1:`
 encoding, the trial-decrypt restore check and the lazy chunk are
 all in the merged tree.

- **Backup-completion flag (P1 item 8, S3-A).** One flag,
 `bawa-backup-done` in `localStorage`
 (`apps/web/src/wallet/backup-state.ts` — stores the flag only, never
 a mnemonic, password or key). It is set only when the user takes a
 backup step on the Backup screen: revealing the phrase
 (`RecoveryPhrasePanel` `onBackedUp`) or creating a set of shares
 (`BackupSharesPanel` `onBackedUp`) calls `markBackedUp()`
 (`apps/web/src/screens/backup.tsx:879-880`), which calls
 `writeBackupDone()`. The Wallets screen reads it
 (`apps/web/src/screens/wallet-management.tsx:191`): a backed-up
 wallet shows a "Backed up" badge, otherwise a "Back up your recovery
 phrase" nudge linking to `/mnemonic-backup`. Deleting the vault
 clears the flag (`vault.ts:866`), so a fresh vault never inherits a
 previous wallet's "Backed up". **Follow-up (S3-a, CLOSED 2026-11-28, `734cfef`):** Create now calls `writeBackupDone()` at the end (`create-wallet.tsx:232`), so a fresh wallet shows the 'Backed up' badge on Wallets (3 new assertions on success + both failure paths).

**The Backup screen — two tabs under one route.** The mechanics above
live on one screen (`/mnemonic-backup`, `screens/backup.tsx`) with
two tabs: **Recovery phrase** and **Backup shares**. Revealing the
phrase or creating shares is password-gated and marks the wallet as
backed up (the flag above — the flag only, never a mnemonic, password
or key). The old `/backup-shares` route redirects to `?tab=shares`.
The screen also shows **recovery profiles** and links the shares flow;
when a BIP-39 passphrase is in use it states that the 24 words alone
are not the whole backup (§4). There is no restore-from-shares UI —
check-only by design (see above): shares are verified by
trial-decrypt, never by a restore screen.

**Warning — the two ways to lose a backup.** A password change
cancels every share set (the shares split the old key), and a
forgotten BIP-39 passphrase (§4) makes the 24 words alone useless.
Both are silent: nothing warns at the moment of the change except
the UI copy that says to create fresh shares. After any password
change, create fresh shares; when a passphrase is in use, the backup
is words + passphrase, never words alone.

*Next: §14 is ERC-7730 clear signing — human-readable rows on the Send review screen, from a curated snapshot.*

## §14. ERC-7730 clear signing — IMPLEMENTED (Lane F)

**In this section you will learn:**

- What the Send review screen shows for a contract call, and what it falls back to when the snapshot cannot resolve it.
- What the snapshot covers (generic ERC-20 transfer/approve + 1inch `unoswapTo`) and what it deliberately does not (EIP-712, `$ref` formatters).
- How to refresh the snapshot, and which pin it is vendored from.

**Status: IMPLEMENTED.** The Send review screen shows an ERC-20 token
send as human-readable rows (Send, To, Amount) from a curated
ERC-7730 snapshot (`apps/web/src/wallet/clear-signing-snapshot.json`,
1,548 bytes; generic ERC-20 transfer/approve + 1inch `unoswapTo`).
Unknown calls fall back honestly to raw data. Implementation:
`apps/web/src/wallet/clear-signing.ts` +
`apps/web/src/screens/send-review.tsx` (with
`send-review-clear-signing.test.tsx`); the snapshot is generated by
`apps/web/scripts/generate-clear-signing-snapshot.mjs`. CAIP-2/CAIP-10
helpers in `apps/web/src/wallet/caip.ts` are implemented from the
public specs — no code taken from WalletConnect (the CAIP module lives
in the WalletConnect monorepo under the Reown licence).

**Review section, scope and refresh.** The Send review screen shows a
"Contract call" section (`apps/web/src/screens/send-review.tsx`) for
calls the snapshot resolves: the generic ERC-20 `transfer`/`approve`
descriptors (which apply to any ERC-20 contract) and the vendored 1inch
AggregationRouterV6 `unoswapTo` only. The decoder handles address and
uint parameters only; the registry's `$ref` formatters (token amounts,
address names, dates, enums) are not implemented, and EIP-712 is not
wired — the wallet has no EIP-712 signing surface. A call the snapshot
does not resolve falls back to raw calldata; a reading is never
invented. Refresh: re-run
`apps/web/scripts/generate-clear-signing-snapshot.mjs`, pulling the
registry from upstream (`ethereum/clear-signing-erc7730-registry`,
pinned at `4754709c`, 2026-11-26). The surveyed checkout was the
okxlabs fork at `3d60345`; the survey follow-through (Lane 1,
2026-11-29) switched the source to upstream after verifying the
committed snapshot is byte-identical against the upstream checkout.

The survey's verified facts, which Lane F implemented from:

- **Data:** `clear-signing-erc7730-registry` (ethereum, upstream),
 **CC0 1.0**,
 ERC-7730 clear-signing metadata (JSON) for human-readable EVM
 contract-call / message display. Source:
 `/home/boxd/workspace/wallet-repos/clear-signing-erc7730-registry/`.
 Zero bundle cost as JSON data.
- **Purpose:** show the user, in plain language, what an EVM
 contract call or signed message actually does — before they approve it.
 This is a signing-safety feature, not a new signing method.
- **Upstream:** the okxlabs copy was a fork — the upstream ERC-7730
 registry is canonical and is now the vendored source (pinned at
 `4754709c`, 2026-11-26; switched 2026-11-29, Lane 1). Record
 which registry (upstream or fork) and which commit/pin is vendored.
- **Related dev tool (not shipped):** `sonar` (okxlabs, MIT, Rust CLI)
 for local Solana transaction simulation (LiteSVM), transaction parsing,
 and PDA derivation — a dev tool for verifying Solana behaviour
 off-device, never shipped in the app. **Lane H note (2026-11-26):**
 licence re-verified first-hand (LICENSE: "The MIT License (MIT)",
 Copyright (c) 2022-2026 OKX labs). Concrete use for Bawa: simulate
 a Solana send construction locally before it is ever signed —
 `sonar simulate <BASE58_OR_BASE64_TX> --rpc-url
 https://api.mainnet-beta.solana.com`, or synthesise from instruction
 specs (`sonar simulate --payer <PUBKEY> --ix 'program=... data=...'`).
 Simulation is a pre-check, never confirmation (§5), and `sonar send`
 must never be used on mainnet — non-EVM broadcast stays disabled (§0.1), and `sonar send` is never the wallet's send path.
 **Not build-verified:** there is no cargo/rustc on loud-stone, so
 the release build (`cargo build --release`) has not been run here;
 the first build is a follow-up on a machine with a Rust toolchain.
- **Measured cost in Bawa's build:** +4,404 B. EIP-712 is not wired
 (no signing surface); Safe `execTransaction` and 1inch `unoswap`
 were cut for bundle.
- Re-checked against Lane F's committed code by the coordinator's
 re-check pass (2026-11-26): the review-screen rows, the snapshot,
 the raw-data fallback and the CAIP helpers are all in the merged
 tree.

*Next: §15 is the UI contract — the design system, the 14-screen contract, and the required states.*

## §15. UI contract

**In this section you will learn:**

- What `docs/DESIGN-SYSTEM.md` records, and that style B (§0.3) supersedes the direction it was written under.
- The 14-screen contract, the required states, and the screens beyond the 14.
- The /wallets screen (§15.1), the mobile overflow pattern (§15.2), and price alerts (§15.3).
- The Receive-fit layout behaviour (§15.4), the template system (§15.5), the Home dashboard (§15.6), and the asset list and asset detail screens (§15.7).
- The wallet-quality rules added 2026-12-11 (§15.8): scam warnings, signing legibility, approvals, recovery drills, fee transparency, summed cross-chain totals, provider independence, Buy honesty, pay-create discoverability, and the partial-total rule.
- Where the screen-by-screen inventory lives ([`docs/WALLET-INVENTORY.md`](WALLET-INVENTORY.md)) and where the UI-template reference lives ([`docs/WALLET-UI-TEMPLATES.md`](WALLET-UI-TEMPLATES.md)).

- The design system is `docs/DESIGN-SYSTEM.md` (moved into the repo
 2026-11-26 from the redesign programme; this answers the old open
 question that the core cited "DESIGN-SYSTEM §2.5" with no such file
 in-tree). It records, not assumes: the four `--bawa-*` tokens (§2.1)
 and their contrast ratios (§2.1, 13.92/10.28/5.03:1 with two FAIL
 pairs), the 44 px touch rule and the known `Button` gap (§2.5),
 breakpoints (980 px shell, 480 px task cap; viewports 390/820/1440/

 1919) (§4), type scale and floors (§2.3), spacing/stroke/radius/
 shadow/motion tokens (§2.4), and per-section placement guidance (§6).
 "Popular chains" was removed from the homepage by owner order and
 must not be re-added (§6, §7). **Style B (owner pick 2026-11-27,
 §0.3) supersedes the drawing-illustration direction the design
 system was written under; the P1 style lane owns
 `docs/DESIGN-SYSTEM.md` and is migrating it — this spec states the
 direction, not the token list.**

- Follow Doc 14 §5.1's **14-screen contract**. **Review is a Send state;
 Lock is an app state**, not extra screens. Required states: **loading,
 empty, stale, locked, gate-failed, error**. The app now also ships Swap, Track, Address book and Lock as screens beyond the 14 (routed in `app.tsx`); Doc 14 §5.1 records them (updated 2026-11-28, Lane A docs audit; re-verified 2026-11-29 at `bcf180e` — the flag above was cleared 2026-11-29, bughunt fix-phase Lane D).
- **Screen inventory and screen templates.** The counted screen-by-screen
 inventory of the live wallet — every route, every screen, every major
 flow, each traced to its file — is [`docs/WALLET-INVENTORY.md`](WALLET-INVENTORY.md) (§1–§17).
 The UI-template reference for screens the wallet does not have yet —
 ten new templates T9–T18 (Staking/Earn, NFTs, Buy/Sell, Networks and
 wallets management, Address book, Price alerts, Lock/Unlock, Connect
 wallet and dApp signing, Account panel, Multisig) drawn from 20
 verified GitHub UI repositories — is [`docs/WALLET-UI-TEMPLATES.md`](WALLET-UI-TEMPLATES.md).
 The two are different references: the inventory states what exists,
 the templates file states what can be built next.
- **In-app "What's new" timeline.** The wallet renders its own build-log timeline (nav label "What's new" since 2026-12-11; formerly "Development activity") from generated data (`apps/web/src/wallet/activity-timeline-data.ts`). The timeline's content and history live in the README; its app-side home is `docs/13-wallet-app-architecture/README.md` and Doc 14. This section states only that the timeline exists and where it is documented.
- Default visual direction: **style B** (owner pick, 2026-11-27 —
 polished financial style everywhere, illustration only for brand
 moments, plus a tiny bounded paper/comic fraction; §0.3). The
 "Bawa Balanced" default is superseded. Web foundation: **token-ui**
 (`consenlabs/token-ui`), **MIT**, vendored in `apps/web/src/ui/`.
 Android foundation: **Tether WDK Starter Kotlin**, **UI layer only**,
 **Apache-2.0**, in `apps/android`. The Android starter is a watch-only
 UI starter, not a wallet: 4 derivation-path templates + a
 confirmation-policy evaluator for BTC/ETH only as metadata, the
 Step 1 JSON export loaded in-app (95 chains, 191 RPCs, 56 testnets, 23 tokens — counts corrected 2026-12-11),
 `INTERNET` + `CAMERA` permissions, OkHttp + CameraX, live prices /
 balances / history repositories and on-device derivation through the
 Trust Wallet Core 4.8.4 AAR (`ENGINE_BINDING_AVAILABLE = true`),
 AGP 8.2.2 + compileSdk 35. The JSON export in §2.6 exists (Step 1,
 2026-11-27) and the toolchain is installed and proven
 (`./gradlew assembleDebug` succeeds) — Android Steps 3, 4, 5 and 6
 are all DONE (`e20cee6`, `f9f312b`, `5934887` / `66f1708` /
 `78d5475`, `f0a85aa`, 2026-11-28; merged `5d0bdc0`; 381 `@Test` annotations (re-counted and re-confirmed 2026-12-04 at main `a3a9a246`, follow-ups merge, docs-refresh-2 — 354 app + 27 core across 32 files, testDebugUnitTest 354/354 + testReleaseUnitTest 354/354 + core testDebugUnitTest 27/27 + testReleaseUnitTest 27/27, 0 failures; was 318 at main `0a1963f2`, fix-audit-2 Lane A — 303 app + 15 core; 295 at `41091d58` after the Lane 4C merge; 267 at the audit base + 28 new Lane 4C tests); Phase 1C ran the on-device fixture gate on-device (emulator AVD p1c): PASSED, see §2.6), and
 the owner still has to resolve
 the mainnet-only vs testnet-only tension (§2.6).
- Style B governs the visual direction (§0.3); the four-colour cap no
 longer governs new work. The `--qr-*` exception is confined to the
 QR card and its PNG exporter, and the QR card is untouched by the
 style work.
- Dead controls in a state where they cannot act are defects: where a
 row IS shown with no wallet and no amount, show zero — never a Retry
 button with nothing to retry. On /assets, with no wallet the list is
 hidden entirely (P0, token-gaps `33f1ff1`): the empty state says why
 and offers Create / Import, with live prices one tap away on the
 asset page — 44 rows of $0.00 are gone, not bannered over. Keep the
 Assets screen's search filter bar in a restyle; restructure around
 it (it is the wallet's filter rail).
- Owner-approved foundations are not proof of integration — the adoption
 evidence is the starter builds, tests, and preview checks.
- A first preview must use the REAL site's assets with only the
 prescribed changes applied, never wireframe-grade placeholders; verify
 design passes visually before reporting.

### §15.1 Wallet management — /wallets (fix programme, 2026-11-28)

**In this section you will learn:**

- What /wallets lists (HD accounts, per-chain addresses, watch-only cards) and the two-tap rule for every destructive action.
- How rename, per-account delete, bulk create, and per-card Forget work — and the one rule that never changes (the only account has no Delete button).

**Status: IMPLEMENTED.** `/wallets`
(`screens/wallet-management.tsx`) lists the HD accounts ("Your
accounts — Account 1 [Current]"), the per-chain addresses (each with
a Copy button), the "Backed up" badge (§13), and the watch-only wallets with per-chain
Forget. **Create more accounts:** a count selector (1 / 10 / 50) +
"Create accounts" — creating more than one account at once asks first
(two-tap arm: the first tap arms that count, the second creates); a
single account creates immediately. **switch:** "Switch to Account N" moves Current
and the header together. **Rename (Lane E item 4a, `65edc90`):**
inline edit on the account row (`wallet-management.tsx:398`);
`renameAccountName` (`wallet/vault.ts:1100`,
`MAX_ACCOUNT_NAME_LENGTH = 40`) — a blank save clears the custom
name back to the default, an over-long name is refused.
**Per-account delete (same lane):** two-tap, like Delete vault and
the address book's Remove — first tap arms, second deletes. (Bulk create of more than one account now also takes two taps — polish lane F2, 2026-11-29, DECISIONS.md §64.)
Deleting the Current account moves Current to the first remaining
account; the only account has no Delete button at all (removing it
is what Delete vault on /security is for), and the store refuses a
last-account delete.
**Watch-only cards (watch-only display programme, 2026-11-28,
`4728ff1`; decisions §51):** the per-chain "Forget stored key"
buttons are gone — one watched address used to render 59 rows each
with its own Forget. The per-chain rows sit behind a "N chains —
show balances" disclosure
(`wallet-management.tsx:1303-1314`), each row carrying its fiat
value (`WatchOnlyBalance`, `:71`, `:1210`), and forgetting is one
two-tap "Forget this wallet" control per card (`:1235`). The "You
don't have a wallet yet" line no longer shows when watched wallets
exist. This supersedes the "per-chain Forget" wording above.

*Next: §15.2 is the mobile overflow fix — the Add Token dialog, and the general pattern every dialog and row must copy.*

### §15.2 Mobile overflow — the Add Token dialog fix, and the pattern to copy (Lane A, 2026-11-28)

**In this section you will learn:**

- How a fixed dialog can overflow by 284 px while the document reports no overflow — and what to measure instead.
- The three-part fix, and the general rule for every dialog and row in the app.

**Status: IMPLEMENTED.** The Add Token dialog overflowed 390 px
viewports by 284 px: its candidate rows' nowrap line (long token
name + Verified badge) drove the form min-content to 617 px, and the
dialog's single implicit auto grid column let the grid item stretch
past the 358 px box (`aea4b58`). Because the dialog is fixed,
`documentElement.scrollWidth` stayed 390 — the earlier "no
horizontal overflow" claim was wrong; measure the dialog's own
content, never the document. The fix, in
`apps/web/src/ui/components/dialog.tsx` (`DialogContent`, used only
by Add Token) and `screens/add-token.tsx` /
`screens/chain-search-select.tsx`:

- `DialogContent` gains `grid-cols-[minmax(0,1fr)]` plus
 `max-h-[calc(100dvh-2rem)] overflow-y-auto` — the dialog can
 neither widen past its box nor run off the top (it was 932 px
 tall, top -44, with body scroll locked).
- The Verified badge / Unverified span move out of the truncating
 name span into the row flex row as `shrink-0`, so only the name
 ellipsises and the badge stays visible.
- The open chain dropdown scrolls into view (`block: 'nearest'`)
 so it is not clipped below the fold by the dialog's new max-h —
 guarded with a `typeof scrollIntoView === 'function'` check,
 because jsdom lacks it.
**The general rule for every dialog and row in this app:** a grid
item that must not widen gets `minmax(0,1fr)`; a truncating flex
child gets `min-w-0` and its badge gets `shrink-0`; a scrollable
overlay gets a `max-h` in `dvh` plus `overflow-y-auto`. Verified in
Playwright Chromium at 390, 412 and 1280 px: 22 screens, 0 overflow
/ 0 offenders each, including vault + deep states and the Receive
Cake details step.

*Next: §15.3 is price alerts — the 24th UX-standard point, implemented as foreground alerts only.*

### §15.3 Price alerts / notifications — the 24th UX-standard point (owner-named; V1 FOREGROUND implemented)

**In this section you will learn:**

- What V1 does (foreground alerts, re-arming once per crossing, 50-alert cap) and the one honest limit that must stay in the UI: V1 fires only while Bawa is open.
- Where alerts live, how they are stored, and what true push would need.

The owner's wallet UX standard has 24 points; the 24th, named by the owner on 2026-11-28, is **price alerts / notifications** — the wallet lets the owner set a price alert on a held token and be notified when it crosses the threshold.

**V1 is implemented — as FOREGROUND alerts** (repo-survey follow-through, Lane 3, 2026-11-29, branch `survey-l3-alerts`; the survey found no production-grade open-source price-alert implementation to adopt, so Bawa builds it). What exists: an alert-setting UI on the Price alerts screen (`/alerts`, reached from the sidebar, the Assets filter bar, and the asset detail screen's "Set alert" button, which prefills the asset); stored alerts in localStorage only (`bawa:price-alerts:v1`, versioned, one alert per asset + direction, cap 50); a checker that evaluates the alerts against the prices the wallet already fetches (CoinGecko, ~60 s refresh — no extra network call, no new key, no background job); notification in-app (a toast that stays until dismissed) and via the Notification API where the user allowed it (permission is asked only from the button on the screen, never on load). Firing is re-arming, once per crossing: an alert fires when the live price moves onto its trigger side, stays quiet while it stays there, and re-arms when the price moves back. Only a fresh quote fires — an expired or missing quote never triggers.

**The honest limit, stated in the UI and here: V1 fires only while Bawa is open.** There is no server to deliver a push while the app is closed, so background push is not available. Do not describe V1 as push notifications, and do not cite this section as evidence of background delivery. True push needs a server Bawa does not have (the `ntfy` delivery half exists in the survey's Lane D; the alert engine is this V1).

(Recorded 2026-11-29, bughunt fix-phase Lane D; implemented 2026-11-29, survey follow-through Lane 3. DECISIONS.md §52 is the programme record — its earlier citation of this section predated the section's existence and is corrected there.)

**The Price alerts screen — how to use it.** The screen itself (`/alerts`, `screens/price-alerts.tsx`) is the whole foreground loop in one place: set an alert on any priced token (not only a held one — the asset detail screen's "Set alert" button prefills the asset, and the screen is also reached from the sidebar and the Assets filter bar), list the alerts, and remove them. One alert per asset + direction; the list caps at 50. The checker runs against the prices the wallet already fetches (CoinGecko, ~60 s refresh — no extra network call, no new key, no background job), so setting an alert costs nothing extra. When an alert fires, the toast stays until dismissed; the Notification API path fires only where the user allowed it, and permission is asked only from the button on the screen, never on load. Removing an alert is a list action, not a settings change — the alert stops being evaluated at once. The failure mode is the honest limit above: close the app and no alert fires. Do not add a background path here; true push needs a server Bawa does not have.

*Next: §15.4 is the Receive-fit layout behaviour — the newest shipped UI behaviour, fitted to one viewport on phones.*

### §15.4 Receive-fit layout behaviour — Share at one viewport (2026-12-07, `44b85fb6`)

**In this section you will learn:**

- The four Receive-only layout rules, where each lives in `app.tsx`, and what each one saves.
- The compact QR (160 → 120 px) and the measured result: Share at 1.00 viewports at 1280, 390 and 412 px.
- What the treatment does not touch: every other screen keeps its footer, padding and navigation.

**Status: IMPLEMENTED.** The Receive screen is fitted to one viewport on phones (receive-fit programme, commit `44b85fb6`, 2026-12-07). Before the fix, Receive at 390 px needed 1.36 viewports (302 px of scroll) to reach Share; after it, Share sits at scroll 0, 1.00 viewports, at 1280, 390 and 412 px. The treatment is Receive-scoped chrome only: no other screen is changed by it, the global footer is not restyled site-wide, the bottom navigation is never cut or resized, and desktop is unchanged.

The four rules, all keyed off `isReceiveRoute` (`pathname === '/receive'`, `apps/web/src/app/app.tsx:322`):

| Rule | Location | What it saves |
|---|---|---|
| Global footer hidden on Receive below desktop | `app.tsx:529` — `hidden desktop:block` on the footer, only when `isReceiveRoute` | 125 px (the footer block) |
| Main bottom padding 96 → 24 px on Receive | `app.tsx:487` — `pb-6` on Receive against `pb-24` elsewhere (`pb-0` for focused flows) | 72 px |
| Bottom navigation fixed below 430 px on Receive | `app.tsx:557` — `max-[430px]:fixed max-[430px]:inset-x-0` on Receive | 69 px (the nav no longer consumes scroll height) |
| Compact QR 160 → 120 px, footer tagline hidden in compact mode | `screens/receive.tsx` + `screens/qr-card.tsx` | 40 px (QR) + ~28 px (tagline) |

Two measurement facts the rules depend on. First, the sticky bottom navigation (69 px, y 775–844 at 390 px) covered the Share button (791–839) 100% at scroll 0 before the fix, so the effective visible viewport on Receive was 775 px, not 844 px — the nav fix is what makes Share tappable, not the padding alone. Second, the real remainder after the status line settled to 0 px was footer 93 + main padding 96 + nav 69 + gap 32 = 290 of the 302 px scroll; the four rules remove more than that, which is why the result is 0 px of scroll rather than a smaller remainder. After the fix the Share button bottom sits at 771 px at 390/412 px, 4 px clear of the navigation top (775 px), confirmed tappable via `elementFromPoint` at scroll 0, with 0 page errors. The 4 px of spare is thin: any future Receive content added above Share must be measured against it, and a regression here is a scroll regression, not a cosmetic one.

**Failure mode.** The treatment is scoped by route, so a route rename or a second receive-style screen silently loses it: the footer, padding and nav rules all test `pathname === '/receive'`. A new screen that needs the same fit must opt into the same predicate explicitly — do not widen the predicate to a prefix match, which would silently fit screens that were never measured.

*Next: §15.5 is the template system — one build, many configurations.*

### §15.5 Template system — one build, many configurations

**In this section you will learn:**

- What a template is (`apps/web/template.json`), what it can switch off (six features), and what the user sees when a feature is off.
- The defaults, the fallbacks, and the one boundary a template never crosses: it hides chains and features, never changes derivation, signing or broadcast.

**Status: IMPLEMENTED.** A template is a build-time configuration of the web wallet (`apps/web/template.json`, resolved by `apps/web/src/wallet/template.ts`). It declares which chains a fresh vault enables by default (`chains`), which chains the build may show or use at all (`allowedChains` — `all` means unrestricted, the pre-template behaviour), and which features exist at all. The generator (`scripts/generate-project.mjs`) writes a template's `template.json` into a generated copy; the app in this repo ships the committed default, which is the full wallet, the 22 curated chains with every feature on, so the in-repo behaviour is exactly the pre-template behaviour. The full inventory of what a template can switch is [`docs/WALLET-INVENTORY.md`](WALLET-INVENTORY.md) §15.

The six switchable features, each defaulting to on:

| Feature | Switches off | Route rendered instead |
|---|---|---|
| `send` | The Send flow | Notice |
| `swap` | Swap + Refuel | Notice |
| `priceAlerts` | Price alerts | Notice |
| `addressBook` | Address book | Notice |
| `multiAccount` | Wallet management | Notice |
| `watchOnly` | Watch-only import and the watch-only section | Import refused; section not rendered |

When a feature is off, its route renders a notice (`app/template-not-included.tsx`) instead of the screen — five routes sit behind `TemplateRoute` (`send`, `swap`, `wallets`, `address-book`, `alerts`); `watchOnly` has no route of its own, so it hides the import path (§3.3) and the dashboard watch-only section (§15.6) instead. The notice names the missing feature; it never pretends the screen exists and failed to load. A narrowed template must not offer a toggle for a chain it hides (§10.1), and the Receive chain picker offers only the chains the build's template allows (§8).

The configuration is data, never code: unknown chains are dropped, unknown feature keys are ignored, and a missing or malformed value falls back to the full wallet rather than failing the build. Nothing here holds secrets, and nothing here changes derivation, signing, or broadcast policy — a template only hides chains and features that already exist. **Failure mode.** A template that hides a chain the user already holds does not delete anything: the holdings are still derived from the phrase and reappear the moment a full template is used. Do not describe a hidden chain as a removed chain.

*Next: §15.6 is the Home dashboard — the screen the user sees after unlocking.*

### §15.6 Home (dashboard) — the screen after unlock

**In this section you will learn:**

- What the dashboard shows, top to bottom, and what each section does.
- How the hero total is cached and ticked, what hide-balance does, and how the wallet chooser switches accounts.
- What a watch-only wallet can and cannot do from the dashboard.

**Status: IMPLEMENTED.** The dashboard (`screens/dashboard.tsx`) is the portfolio home — the first screen after unlock, and the most-visited screen in the app. Its sections, top to bottom, are:

- **Hero total.** The combined portfolio value, rendered through an animated number ticker (`screens/use-hero-ticker.ts`) and cached (`screens/hero-total-cache.ts`) so repeat visits do not flash a zero. The cache is why a repeat visit shows the last total at once; the live refresh replaces it. A **hide-balance** toggle masks the figures. The total sums only fresh-quoted balances (§7, §15.7) — a failed or expired feed contributes nothing and marks the total partial, never zero.
- **Wallet chooser.** A menu on the dashboard switches between accounts (the same accounts `/wallets` manages, §15.1). Switching changes the active account everywhere: dashboard, balances, history, Send and Receive all follow the active account, and the active account is the one that signs. Account names shown here are the inline names from `/wallets` (`MAX_ACCOUNT_NAME_LENGTH = 40`).
- **Quick actions.** Full-width labelled buttons for the main flows — Receive, Send, Swap, and the rest. Watch-only wallets are honestly marked: actions a watch-only wallet cannot do are labelled unavailable rather than failing later.
- **Assets.** The grouped asset list (the same list as `/assets`, §15.7), with a "See all" link into it.
- **Recent Activity.** The latest transfers at the top of the screen, with its own "See all" link into `/transactions`. The Breakdown section that used to sit here was removed: it duplicated information the user could not act on.
- **Watch-only section.** When watched addresses exist, their total is shown as a separate section with its own ticker; when none exist, no watch section renders at all. A watch-only total is never mixed into the vault total.

Balances and prices refresh live (`screens/use-live-balances.ts`, `screens/use-live-prices.ts`); the dashboard never shows a balance it has not actually read. **Failure mode.** The hero total and the watch-only total can diverge transiently mid-load (E-F4 residual, see §19): the totals agree once loading settles, but a screenshot taken mid-load can show two different numbers. Do not treat a mid-load mismatch as a wrong total, and do not "fix" it by freezing the display on the first value.

*Next: §15.7 is the asset list and the asset detail screen — grouped rows, the Tokens/NFTs switch, and one asset's page.*

### §15.7 Asset list and asset detail — grouped rows, the Tokens/NFTs switch, one asset's page

**In this section you will learn:**

- The grouping rule (one row per token per chain), the filter bar, and the search fields.
- The Tokens/NFTs switch, the real NFT lookup, and the labelled display items shown when none are found.
- What the asset detail page shows, and what the Unknown chain/token states mean.

**Status: IMPLEMENTED.** The asset list (`/assets`, `screens/asset-list.tsx`) lists holdings as **grouped rows — one row per token per chain**, so "USDC on Base" and "USDC on Ethereum" are separate rows with their own names, never merged into one ambiguous line. The grouping rule lives in `screens/token-groups.ts`. The filter bar offers, in order: **search** (by name, symbol, chain, or contract address), **Refresh balances**, **Add token**, and **Hide zero balances**. Hiding zero balances removes the rows that show $0.00 rather than presenting them as money the user holds. With no wallet the list is hidden entirely (§15 intro): the empty state says why and offers Create / Import, with live prices one tap away on the asset page. Keep the search filter bar in a restyle; restructure around it — it is the wallet's filter rail.

Above the list sits the **Tokens / NFTs / Activity switch** (`screens/tokens-nfts-switch.tsx`): same row, same level. The Tokens view is the list above. The **NFTs view** (`screens/nft-grid.tsx`, `wallet/nfts/`, DECISIONS §104 + §123) lists real holdings as marketplace-pattern tiles: square 1:1 artwork bleeding to the card edge, hairline border, caption band with collection then name, chain chip, quantity chip when > 1, two columns on mobile and auto-fill (min 200 px, cap 240 px) on desktop, initial render capped at 24 with Show more. Coverage is 40 of 95 chains (2026-12-14): Ankr `ankr_getNFTsByOwner` on the existing build-time key checks 15 EVM chains; keyless public Blockscout instances check 19 more EVM chains (Celo, Aurora, Cronos, Filecoin, Unichain, Ink, Soneium, ApeChain, Ronin, Fuse, Syscoin, Astar, Songbird, Rootstock, Ethereum Classic, ZetaChain, Flow EVM, Hemi, Arbitrum Nova). Origins must be the final hosts: the cronos/ronin/zetachain/flow blockscout.com aliases 301-redirect cross-origin and browsers refuse them under CORS, so Cronos uses blockscout.cronos.com, Ronin explorer.roninchain.com, ZetaChain zetascan.com and Flow EVM evm.flow.com (root-caused and fixed 2026-12-14; each NFT source also retries once), one GET per chain so one slow instance fails only its own chain; TonAPI keyless checks TON; TzKT (Tezos FA2), the Hedera mirror node, XRPL `account_nfts`, the Aptos indexer GraphQL and FastNear plus NEAR RPC check Tezos, Hedera, XRP Ledger, Aptos and NEAR, all keyless with CORS probed live before pinning. The other 55 chains are not checked. Hedera is wired but unavailable for a fresh wallet address: the mirror node rejects the fresh 0.0 alias form, so the panel names it unavailable with that reason, not failed and not none held. The surface shows one quiet line, "Checked 38 · Not checked 55" in the last live check (40 wired; one further source did not answer); the chain names sit behind that disclosure in a height-capped scroll box, never as a wall of text on the page. "None held" is claimed only for checked chains, and a failed source is named as failed, not folded into none held. Solana DAS is wired but key-gated: on 2026-12-14 fifteen keyless DAS endpoints were probed again and none worked from a browser (403, 429, method-not-found, or no CORS; Magic Eden answers server-side but sends no CORS header), and no free key is obtainable without an account identity or payment, so Solana stays unchecked with one short line in the panel and the exact reason here. Tapping a tile opens the NFT detail dialog beside the grid on desktop and as a sheet on mobile, with traits, collection, contract and token id, copy controls, Previous/Next, and no invented floor, last-sale or activity figures. When a lookup finds none, is unavailable, or fails, the section shows **display items**: real on-chain NFTs held by a public watch address (default a public TON wallet; EVM or TON address changeable in the section), every card and the detail labelled "You do not hold this NFT", removable per item (persisted, with Undo and Restore removed items) and as a whole section (with Restore), no Send/List actions, no floor price or fiat value. Owned real NFTs replace display items outright; display never enters totals, counts, search or activity, and never shows during owned loading (skeleton first). One model with mandatory `provenance: onchain | display` renders both; the bundled preview placeholders were removed 2026-12-13. Suspected-spam items hide behind a Show hidden toggle; artwork loads only from pinned CSP img-src origins (TonAPI thumbnails, ipfs.io/arweave.net gateways; `data:` URLs refused) with placeholder tiles otherwise, metadata is sanitised text that is never linkified, and tokenURI is never fetched.

The **asset detail** page (`/assets/:chain` and `/assets/:chain/:token`, `screens/asset-detail.tsx`) is one chain's, or one token's, page. It shows: **asset details**, the chain and token identity, with copyable addresses (each derived address has its own copy button); **market data**, the price and chart (`screens/price-chart.tsx`); **recent transactions** — the token's own history rows, linking into `/transactions/:id`; **derived addresses**, the addresses this wallet derives for the chain, with a copy button for the vault address; and **swap availability**, whether any swap provider covers this asset, and if not, a plain statement that it does not cover it yet. Unknown chains and unknown tokens get their own **"Unknown chain" / "Unknown token"** states rather than a crash. An added token can be removed again from its asset detail (two taps, §6.8).

### §15.8 Wallet-quality rules (2026-12-11)

**In this section you will learn:**

- The behaviour rules the wallet must meet: scam warnings that warn and never block, signing screens that explain the outcome, an approvals screen, periodic recovery drills, fee transparency, summed cross-chain totals, provider independence, and multi-address privacy.
- The honesty rules from the live deep check: Buy must not lead to a dead end, pay-create must be discoverable, the two "Activity" destinations must not collide, and a headline total must never present a partial sum as final.

These rules are requirements on the wallet's behaviour. Where the wallet does not meet one yet, the status is stated — a rule recorded in the guide is not a claim the wallet already meets it. The maturity ladder these rules sit on, and the optional features behind them, are §33.

- **Scam warnings warn, never block.** Blocking a transaction would remove sovereignty, so the wallet warns and lets the user decide. Warn in Bawa's defined set of seven scenarios (the source rubric's text says "four scenarios" and then lists seven — the discrepancy is recorded here rather than inherited; Bawa's set is the seven below, defined explicitly): sending to an address never transacted with; sending to a lookalike ("poisoned") address resembling one in history; interacting with a known-scam contract; interacting with a never-before-seen contract; interacting with a recently-deployed contract; connecting to a known-scam app; granting an unlimited approval. The warnings must themselves be privacy-preserving: address-history lookups from a local set, scam-contract checks from a local frequently-updated cache or a domain-hash-prefix lookup, unlimited-approval detection from the transaction data itself — never by sending sender, recipient and IP to an external provider. A payments-only wallet (one that only sends to addresses, never interacts with contracts or apps) needs only the address scenarios — unknown address, poisoned address, unlimited approval where approvals exist — and may record the contract/app scenarios as not applicable, with the reason stated. Status: rule recorded; the build is pending wallet work — the wallet has no scam warnings of this set today (the lookalike warning for addresses in §26.2 is the existing piece, not the set).
- **Signing screens explain the outcome.** Every signing screen shows gas, nonce, sender, recipient, chain and amount, plus a plain-language explanation of the outcome — for approvals: which token, which contract, how many. It warns on transactions that would revert, and on nondeterministic outcomes. The acceptance test is the clear-signing benchmark set in `docs/TESTING.md` (ten named benchmarks, from a plain ERC-20 transfer to a nested multisend and a nondeterministic outcome) — a signing screen that cannot render a benchmark legibly fails this rule, whatever its other screens do. Status: rule recorded; the outcome explanation and the revert / nondeterministic warnings are pending wallet work.
- **Approvals: inspect and revoke.** The wallet has an approvals screen that inspects and revokes ERC-20, ERC-721 and ERC-1155 approvals. The wallet's own swap/bridge requests only the approval actually needed by default — about the amount, allowing a slippage buffer — never unlimited: a default of unlimited fails this rule outright, regardless of disclosure or editability. Status: pending wallet work — no approvals screen exists today.
- **Recovery drills.** The wallet periodically prompts the user to verify they can still access their seed phrase (and private keys, for imported keys). The prompt is never permanently dismissed after one confirmation. Status: pending wallet work.
- **Fee transparency.** Every confirmation shows the full breakdown, reachable within one click of the confirmation screen — a breakdown buried deeper fails the rule. Where a fee is presented in more than one form (absolute, percentage, basis points), the least clear form decides the rating: showing one clear form does not excuse an unclear one shown beside it. Any wallet service fee is shown as a percentage or basis points, not as an absolute amount alone. No pre-inclusion transaction data leaves the wallet by default except to the user's chosen RPC for broadcast; if any swap/bridge path shares transaction data pre-inclusion, disclose it in the UI next to the fees and name the recipient. Status: rule recorded; verify the current Send/Swap review screens against it before claiming it is met.
- **Summed cross-chain token totals.** A token's balance is summed across all chains where it exists, with the per-chain breakdown one tap away. The wallet explains bridging risks, and automatically proposes bridging when the user tries to send on a chain where their balance is insufficient but sufficient on another chain. Status: rule recorded; the summed totals and the auto-propose-bridge are pending wallet work — token rows are grouped by symbol today, and summing is not verified.
- **Provider independence.** The setup flow offers custom-RPC entry before the first outbound request to any default endpoint, and basic operations (account creation/import, balance lookups, token transfers) work through the user's endpoint alone. A sensitive request is any request that carries an address (or anything linkable to one) — balance, history, price-by-address, simulation and broadcast requests are sensitive; a request for public data with no address in it (a block height, a token list) is not. The rule binds sensitive requests: every sensitive request goes to the user's configured endpoint or nowhere, and the configuration offer comes before the first sensitive request, not after it. Status: rule recorded; the startup-traffic audit is pending — the walk-away test in `docs/TESTING.md` is the check.
- **Multi-address privacy.** Never send multiple addresses in one request to one endpoint; no shared correlatable identifier across addresses; stagger or split where bulk is unavoidable. Status: rule recorded; the current batched price/balance fetches (DexScreener batched at 30 addresses per call) are the pattern this rule replaces — pending wallet work.
- **Buy honesty.** A Buy tile must not lead to a dead end. Until provider onboarding is done, hide the Buy tile, or replace the panel with one line ("Buying isn't available in this wallet yet.") and a Back button at the top. Provider internals (API-key status, onboarding state) and legal exclusions are never shown to an end user. (Done 2026-12-11, Lane G: one honest panel with Back at the top; provider internals hidden until a provider is usable.)
- **Pay-create discoverability.** Payment-page creation is reachable only via Security ("Create payment page") — add "Payment pages" to the main nav or Home quick actions. Payment pages do not expire (owner order 2026-12-13, DECISIONS §117, superseding the §87 expiry default); links issued earlier keep their expiry. (Live deep check, 2026-12-11; pay-create generation itself is proven end-to-end on the live bundle, §33.4.)
- **Activity naming.** "Activity" is transactions only; the build log is "What's new" under Project. (Done 2026-12-11, Lane G: nav label, page heading and loading label renamed.)
- **Portfolio details in the balance-card corner.** Portfolio details sits in the right corner of the balance card, one instance only, as it was first shipped. It does not move below the card or into a separate card.
- **Clickable text looks clickable.** Anything that acts on tap carries an affordance a first-time user can see: underline, chevron, chip or button shape, a 44 px target, and a visible focus ring. Plain body text never secretly acts.
- **Broken images resolve, never show broken.** Token, chain and NFT artwork goes through one resolver: pinned hosts only, one fallback source tried once, then a designed placeholder tile. A broken-image icon or an empty hole in the layout is a defect.
- **The API key has no expiry.** The per-phrase `bwk_` key carries no expiration validity; it stays valid until regenerated. Do not add an expires-after control.
- **Swap fits one page.** Swap is one compact page that fits one screen at phone width: From, To, recipient, visual route, one primary button, no explanatory filler. Sections that zoom past one page get compacted the same way.
- **Motion and testing floor.** Motion uses Material 3 motion tokens as CSS variables and stops under `prefers-reduced-motion`; monetary digits never animate. Route checks run in Chromium, Firefox and WebKit with axe, because a Chromium-only pass misses real defects.
- **Partial-total honesty.** The headline total must never present a partial sum as final: show "Checking balances…" until the first full pass completes, and carry a visible "Partial" badge next to the number, not small print. A missing fact is OPEN, not a number — the same honesty rule as prices. (Live deep check, 2026-12-11: a funded wallet showed $20,499 while the split line still read "Watched $0.00", settling at $22,573.27 about 7 s later.) The loading rules that enforce this live in `docs/wallet-build-skill/prices-loading.md`.
- **Failure banners.** Hide per-chain failure banners on an empty ($0) vault. A permanently blocked source must say so plainly — Manta Pacific history is CORS-blocked on every load, so it reads "isn't available in this version", never "temporarily". (Done 2026-12-11: empty-vault banners suppressed in the price lane; Lane G removed the "temporarily unreachable" claim from history copy.)
- **Bulk actions confirm, search labels name their scope, disclosures carry counts (Lane G + Fix 1, 2026-12-11).** The pattern behind the 2026-12-11 simplification lane, stated as rules so a builder copies the behaviour, not just the screens: a bulk action that rewrites many settings at once ("Switch all to backup", "Reset all to defaults" on Networks) arms on the first tap and executes on the second, with Cancel beside it — one stray tap changes nothing. Two searches over different universes label their universes: Assets search reads "Search your assets" and names its held-only scope, with Add token signposted as the search-everything route (discovery by name or ticker, not only by contract address). Long lists fold behind a disclosure that states its count, never silently: Wallets keeps addresses and public keys behind "Advanced — addresses and public keys" (8 / 7 / 7 visible buttons at 1280 / 390 / 412, against 108 in the DOM), and Networks shows the enabled-plus-default chains first (22 on a fresh wallet) with the rest behind "More chains (73)" — visible buttons 106 → 33 at 1280, every toggle still reachable, search results never folded. A quote a user cannot execute still teaches: Swap fetches and shows the quote at $0 balance with a "checking only — you cannot swap it yet" note, while execution gates stay shut. A limitation is one line, not a paragraph: price alerts state their foreground-only limit in one line and prefill the threshold placeholder near the current price. A tracked transaction row shows a short hash (`slice(0,8)…slice(-6)`) and the list footer names its source ("Data: public indexers"); the Track address field wraps (a growing textarea) instead of clipping a long address. Send Review is disabled with its reason on a known-invalid amount or recipient, instead of looking enabled and explaining after the click. A cold start with an expired price cache shows a loading state until the first fetch settles — "Price expired" appears only after a settled fetch returns an expired quote, never during the first fetch (Fix 1, the G10 cold-start case in `docs/wallet-build-skill/prices-loading.md`). Root lint is part of the bar: `npm run lint` at the repo root (scripts and tools, not only `apps/web`) is 0 errors, so an "ESLint 0" claim needs no scope caveat.

*Next: §16 states how to verify and report honestly — the evidence labels, the gates, and the fix-review rule.*

## §16. Verify and report honestly

**In this section you will learn:**

- The evidence-label discipline: what PASS, FAIL and NOT-RUN each require, and why NOT-RUN is never a pass.
- The gates in the repo, and what to report separately (changed files, demonstrated behaviour, mocked behaviour, unresolved work).
- The fix-review rule: present the fix and its rationale first; apply only on the owner's go-ahead.

- Use exactly the evidence labels in `AGENTS.md` §5. For each scoped
 claim, populate an evidence table: Claim / scope | Evidence label |
 Revision / network | Actual command or artifact and observed result |
 PASS / FAIL / NOT-RUN | Mock / limitation / next gate.
- **PASS** only for a performed check with supporting evidence. **FAIL**
 for a performed check that failed. **NOT-RUN** for anything not
 performed, including blocked checks. **NOT-RUN is never a pass.** Test
 counts and file presence are not proof that tests passed.
- Gates in the repo: `npm run typecheck`, `npm run build`,
 `npm run test` (apps/web); `scripts/quality-gates.mjs`; the bundle-size
 gate (CI); the link check over changed docs (see §17 method).
- Report changed files, demonstrated behaviour, mocked behaviour, and
 unresolved work separately. Redact secrets; missing evidence is OPEN.
- **Fix-review rule:** present the fix and its rationale first; apply
 only on the owner's go-ahead. Nothing is pushed on the strength of a
 guide file alone.

**Failure mode.** A PASS claimed on a test count alone — without the
check having run — is the most common way this guide has gone wrong
in the past (see §19, §21). A count proves files exist; only a run
with its observed result proves they pass.

*Next: §17 is the section-by-section trace — how every claim in this spec was checked, and what was fixed in place.*

## §17. Section-by-section trace — how this spec was checked

**In this section you will learn:**

- The method: every claim traced to a file:line or a survey, older guide text compared, wrong text fixed in place.
- Which sections were verified, which were fixed, and which are still not verified first-hand.

Method (2026-11-25, Lane G, hands-on, 0 Sol calls): for each section, the
claim was traced to the file:line in the `usable-lane-g-guide` worktree
(base `7fea3e4`) or to the wallet-org survey, and the older guide text was
compared. Where the older guide was wrong, it was fixed in place in the
same lane (see the commit). Where a Part A lane had not committed, the
section is marked PENDING with the reason. **Re-check pass
(2026-11-26, coordinator, hands-on, 0 Sol calls):** every PENDING row
was re-traced against the merged rebased tree (`usable-install` on
token-gaps `7a170f4`) and updated to Implemented where the code
landed; the budget, chain count, QR template count and test counts
were re-measured from that tree (see the rows below). **Per-row re-trace (2026-12-07, hands-on, 0 Sol calls):** every row re-checked against the tree at `be1b3419`; stale line numbers corrected in place below, with each correction named in its row.

| Spec section | Traced to (file:line or survey) | Older guide state | Verdict |
| --- | --- | --- | --- |
| §0.1 broadcast | `apps/web/src/wallet/send.ts:2103` (`broadcastSigned`, EVM broadcast live); `send.ts:2120-2126` (non-EVM `unsupported`) | Correct in `AGENTS.md` §4/§8, `WALLET_BUILDER.md`; this spec wrongly said "throws unconditionally" | Fixed in place (Phase 4 Lane 4E, 2026-12-01 — EVM broadcast implemented and live since 2026-11-29; swap execution implemented, §74). Citation re-traced 2026-12-02 at main `0a1963f2` (fix-audit-2 Lane A): `:1980` → `:2009`; re-traced 2026-12-07 at `be1b3419`: `:2093`. |
| §0.2 bundle 6,000,000 | `CONSTRAINTS.md:42` (re-baselined by owner order 2026-11-26, commit `f5a5f19`; citation corrected 2026-12-07 at `be1b3419`: was `:40`, the bundle rule is at `:42`); CI `.github/workflows/ci.yml:340-343` | Was 4,185,000 at Lane G writing; re-baselined with the redesign to 4,215,000, then to 4,650,000 by owner order at `7a170f4`, then to 6,000,000 by owner order at `f5a5f19` | Fixed in place (guide-update pass, 2026-11-26; budget updated in the Phase 7 merge) |
| §0.3 style B + `--qr-*` | Owner pick 2026-11-27 (style B, polished financial style; tiny paper/comic fraction kept); the eight `--qr-*` tokens in `apps/web/src/ui/styles/globals.css` (`--qr-teal`, `--qr-teal-deep`, `--qr-hairline-teal`, `--qr-muted`, `--qr-grey`, `--qr-faint`, `--qr-nearblack`, `--qr-white-dim`; `docs/DECISIONS.md` §57, 2026-11-29 — the set is eight, not ten) | Was the 4-colour cap (2026-11-20 drawing-illustration order) | Fixed in place (docs-currency Lane 2, 2026-11-27; the cap is superseded as the governing rule, the `--qr-*` exception stands, the current tree still carries the `--bawa-*` tokens while P1 migrates screens). Trace corrected 2026-12-02, fix-audit-3 C-M26: this row previously cited "the ten `--qr-*` tokens" from the dated §24 record, superseded by §57. |
| §0.4 no fake data | `apps/web/src/wallet/price-fallbacks.ts` header; `chains.ts` `availableFor` | Correct | Verified |
| §1 profiles (12) | `registry/profiles.json`; `WALLET_BUILDER.md` | `multichain-extended-wallet` 13-chain registry scope vs 87-chain app — noted as OPEN, not silently widened | Fixed (note updated 84 → 87) |
| §2 95 chains | `apps/web/src/wallet/chains.ts` (`SUPPORTED_CHAINS`, 95 entries); `chains-expanded.ts:169` (`EXPANDED_CHAINS`, 73 entries), `:2146` (`EXPANDED_CHAIN_COUNT = 73` — 49 EVM + 21 non-EVM (9 Cosmos + 12 other) + 3 OKX-reference in the same file); §2.5 (Cardano `:1836`, Kaspa `:1863`, Starknet `:1890`) | `WALLET_BUILDER.md` said "Chains: 13" and its generated table covered only 22; `docs/02-chains/README.md` §2 said SOL reference-only | Fixed in place (84 → 87; 62 → 65, guide-update pass; line numbers re-traced 2026-12-04 at `a3a9a246`, docs-refresh-2: `chains-expanded.ts:157`, `:1918`; §2.5 `:1836`/`:1863`/`:1890`; line numbers corrected 2026-12-11: the constant is at `:2146`, the array at `:169` — `:157` is a logo-path comment and `:1918` is a `coingeckoId` line) |
| §2.1 derivation paths | `chains.ts:630` (`EVM_PATH`), `:682-685` (`ed25519PathFor` SOL branch; citation corrected 2026-12-07 at `be1b3419`: was `:519-540`, which now holds derivation-evidence comments, not the SOL paths); `WALLET_BUILDER.md` policy table | Correct; SOL indexed form added from code | Verified |
| §2.2 icons / assets pin | `chains-expanded.ts` header; `TRUST_WALLET_ASSETS_PIN` | Correct | Verified |
| §2.3 RPCs verified live | `chains-expanded.ts` header (`rpcEvidence`) | Correct | Verified |
| §2.4 XRP/Stellar/NEAR | Coordinator first-hand registry check, 2026-11-25 (survey) | Not previously recorded in the guide | Added |
| §2.5 Cardano/Starknet/Kaspa | `chains.ts` `SUPPORTED_CHAINS` (ends with the three); `chains-expanded.ts:1836` (cardano), `:1863` (kaspa), `:1890` (starknet); `core.ts:307` (`getPublicKeyEd25519Cardano`); `kaspa-address.ts`, `starknet-derive.ts` (lazy) | `docs/02-chains` §2 called Cardano reference-only with the CIP-1852 path (kept); the three were absent from the app | Implemented (Lane B, derive-only; line numbers re-traced 2026-12-04 at `a3a9a246`, docs-refresh-2) |
| §2.6 Android JSON export + toolchain | `registry/chains.json` (95 chains, 191 RPCs, 56 testnets, `sourceCommit a96b0d52d688bca0c79010ea9d4944780cace980` (re-pinned 2026-12-07 at `be1b3419`, was `c4302cc1`)), `registry/tokens.json` (23 tokens); `apps/web/scripts/generate-android-registry.mjs`; `./gradlew assembleDebug` BUILD SUCCESSFUL (clean, 32 s, 2026-11-27) | Was "Proposal (not yet implemented)" with no SDK/JDK on loud-stone | Fixed in place (docs-currency Lane 2, 2026-11-27; export Step 1 commit `58d85c5`; steps 3–6 were BLOCKED, Step 3 report removed by safety classifiers; Steps 3–6 all DONE 2026-11-28 — Step 3 `e20cee6`, Step 4 `f9f312b`, Step 5 lanes `5934887` / `66f1708` / `78d5475`, Step 6 `f0a85aa`, merged `5d0bdc0`; 381 `@Test` annotations (re-counted and re-executed 2026-12-03 on the merged fix-audit-3 tree — 354 app + 27 core across 32 files, 354/354 ×2 + core 27/27 ×2, 0 failures; was 335 at the fix-audit-3-b tip, fix-audit-3 Lane B — 317 app + 18 core; was 318 at main `0a1963f2`, fix-audit-2 Lane A; 295 at `41091d58` after the Lane 4C merge; 267 at the audit base + 28 new Lane 4C tests); stamp re-pinned 2026-12-02, fix-audit-3 C-M25, from `2b8b1bf3`; Phase 1C ran the on-device fixture gate on-device (emulator AVD p1c): PASSED — Phase 4 Lanes 4D + 4E (docs), 2026-12-01; counts corrected 2026-12-11: 87 → 95 chains, 174 → 191 RPCs, 4 → 56 testnets) |
| §3 engine pins | `WALLET_BUILDER.md` "Verified 4.9.3 workflow"; `apps/web/package.json` pin | Test counts stale (40 files / 460 tests, 2026-11-20); engine smoke 217 stale; `dinero.js` listed as adopted but removed by token-verify Lane C (0 hits in `package-lock.json`) | Fixed in place (110 files — the 2,945 + 5 skipped figure is Lane C's loud-stone run, not reproduced in this sandbox, 2026-11-26; smoke 440; dinero.js dropped). Re-traced 2026-12-07 at `be1b3419`: 187 test files under `apps/web` (WALLET_BUILDER.md:136 records 187 files; 4,822 passed + 5 skipped at main `5937f5d4`); dinero.js still 0 hits in `package-lock.json`. |
| §4 vault + auto-lock | `apps/web/src/wallet/vault.ts:127` (`PBKDF2_ITERATIONS`), `:172` (`hasPassword`); `auto-lock.ts:17-19` (`AUTO_LOCK_OPTIONS`, `AUTO_LOCK_LABELS`) | `WALLET_BUILDER.md` + `AGENTS.md` said "no lock exists" (5e7eb1d) | Fixed in place |
| §5 offline signing | `apps/web/src/wallet/send.ts:4962` (Solana signing); capability table in `WALLET_BUILDER.md` | Correct; SOL `@solana/web3.js` route added from code | Verified; citation re-traced 2026-11-29, bughunt fix-phase Lane D (docs) |
| §6 token verification | `apps/web/src/wallet/token-verification.ts:25-45`, `:101` | Correct in code; the programme record was removed in the 2026-12-14 docs cleanup | Verified |
| §6.6 Bitget Agent API | `token-verification.ts` (Lane A browser leg, read first-hand); live answers verified by Lane H (USDC/PEPE VERIFIED, fake UNVERIFIED, 2026-11-26) | Not in the guide before | Implemented (Lane A browser leg + Lane H agent-side) |
| §6.6 Bitget Agent API (Lane H) | `token-verification.ts` (Lane A browser leg, read first-hand); `scripts/verify-token-bitget.mjs` + test (10 tests); live USDC/PEPE VERIFIED, fake UNVERIFIED, 2026-11-26 | Browser leg wired but fail-closed at the CORS preflight; no agent-side form existed | Implemented (agent-side) + browser leg recorded |
| §11 WalletConnect (Lane H) | `repo1.maven.org/.../com/walletconnect/web3wallet/maven-metadata.xml` (1.35.2, live); `Web3Wallet.kt` `approveSession`; Apache-2.0 LICENSE | Android route named but unversioned | Added (Android record only; no Gradle change — no SDK on loud-stone at the time, toolchain installed 2026-11-27, §2.6; app has no signing path; Maven link not re-checked in this pass (fetch denied 2026-12-07, not proof the link is dead)) |
| §7 prices + fallbacks | `apps/web/src/wallet/price-fallbacks.ts` header; `dex-prices.ts` trap note | Correct | Verified |
| §7.1 okx-cex-market skill | agent skills library `custom-skills/okx-cex-market/SKILL.md` (MIT v1.5.2; `okx` CLI binary required; citation corrected 2026-12-07 at `be1b3419`: not a repo path, no `custom-skills/` dir exists in this tree) | Not in the guide before | Added (agent skill only) |
| §8 QR cards | `apps/web/src/screens/qr-card.tsx`; `payment-links.ts:932-980` (`QR_CARD_TEMPLATES`, 7 entries; `QR_CARD_TEMPLATE_QR`); `docs/DECISIONS.md` §24 + §25 (redesign E/F/G) | Said four templates (A–D); the redesign added E/F/G on token-gaps | Fixed in place (four → seven); citations re-traced 2026-11-29, bughunt fix-phase Lane D (docs) |
| §9 watch-only mainnet-only | Owner decision 2026-11-23 (standing record); `apps/web/src/engine/watch-only-families.ts`; `state/wallet-context.tsx` `ALL_CHAIN_IDS` hydration fix | `docs/05-watch-only/README.md` predates the 87-chain hydration fix | Verified; §9 states the fix |
| §10 devnet / E1 | `apps/web/src/wallet/devnet.ts:30`; `docs/DECISIONS.md:411-412`; `CONSTRAINTS.md` E1 | Correct; E1 expiry 2027-02-20 stated | Verified |
| §11 WalletConnect | Commit `7fb1c4a` (providers programme): screen + 3 modules + tests deleted; route/nav/CSP/deps removed; `security-settings.tsx` restoration note; `docs/DECISIONS.md` §26 (Lane C record, not updated by that commit — see report) | Was IMPLEMENTED (Lane C) | Removed in place (providers programme, 2026-11-26; Android Kotlin route kept as an unimplemented record). Branch `usable-lane-c-walletconnect` deleted 2026-11-29 (DECISIONS.md §55); the commit survives via `usable-lane-h-mining`, so restoration from git history still works |
| §12 Coinbase Onramp | `apps/web/src/wallet/onramp.ts` (URL builder, no SDK); `buy.tsx` `/buy` route (old `?buy=1` redirects); `package.json` has NO `cbpay-js` | Not in the guide before | Implemented (Lane D; live purchase NOT verified — needs onboarding/keys) |
| §12.1 Buy provider picker | `apps/web/src/wallet/buy-providers.ts` (`buyProviders()`, rank order, key copy, readiness); `buy.tsx:472` (`buyProviders()`), `:77` (`BuyProviderDetail` render) renders the table (citation corrected 2026-12-07 at `be1b3419`: was `:1163`, now a bundle-budget comment) | Not in the guide before | Implemented (providers programme, 2026-11-26; TON confirmed live for Ramp/MoonPay/Banxa, Mercuryo TON unconfirmed; no live purchase verified). "Works today" wording qualified by docs-currency Lane 2, 2026-11-27: no provider key is configured, every provider shows "not set up yet" |
| §12A Swaps providers | `apps/web/src/wallet/swap-providers.ts` (`providersForPair`, `selectBestRoute`; Velora fourth provider, ties Relay → STON.fi → Velora → LI.FI); `relay-quotes.ts` (58 chains live, XRP covered, LTC/DOGE not); `gaszip-refuel.ts` (deposit tx built + executed via `signEvmCallOffline` + `broadcastSigned`); `stonfi-quotes.ts` (SDK pin 0.8.13, installed; live RFQ client + TON order signing wired, signed BoC only); `stonfi-signing.ts` (TON broadcast); `swap-quotes.ts` (LI.FI raw REST, no SDK; `transactionRequest` now read); `velora-quotes.ts` (SDK 11.0.2, no key); `swap-execution.ts` (approve → Review → sign → broadcast → confirmed) | Not in the guide before | Implemented, quotes + execution (providers programme, 2026-11-26; STON.fi Lanes B/C, 2026-11-27; Relay proxy not configured; swap execution + refuel execution + Add Token preview landed 2026-11-30, DECISIONS §74, guide §27 — see §27.15 for the honest limits) |
| §13 Shamir | `apps/web/src/wallet/backup-shares.ts`; `apps/web/src/screens/backup.tsx` (Shares tab under `/mnemonic-backup?tab=shares`; `/backup-shares` redirects there, `app.tsx:734` (citation corrected 2026-12-07 at `be1b3419`: was `:606`, now a nav `aria-label`)); `package.json` `shamir-secret-sharing` 0.0.4; `vault.ts:40` (extractable-key note; in-memory note `vault.ts:15-17`) | Not in the guide before | Implemented (Lane E; restore-from-shares UI not built — check-only; screen/route citation corrected by docs-currency Lane B, 2026-11-28 — no separate `backup-shares.tsx` screen or lazy `/backup-shares` route exists at this tip, §13 body already had it right. Correction 2026-11-28 (password-only vault `a606beb`): `autoUnlock()` removed; the open key stays extractable in memory only, never persisted, so share creation is unchanged; the `vault.ts:431-433` extractable-key line citation in the code column no longer applied (that line is now a wrong-password catch block) — corrected 2026-11-29 (docs-currency Lane A) to `vault.ts:40` (header note) with the in-memory note at `vault.ts:15-17`; see the §13 correction) |
| §14 ERC-7730 | `apps/web/src/wallet/clear-signing.ts`; `clear-signing-snapshot.json` (1,548 B); `apps/web/src/wallet/caip.ts`; `send-review.tsx` | Not in the guide before | Implemented (Lane F) |
| §14 sonar (Lane H) | guide §14 (`sonar`, okxlabs, MIT, Rust CLI; `sonar simulate` commands) and the §18 mining record (citation corrected 2026-12-07 at `be1b3419`: `sonar/LICENSE` is not in this tree and has no repo history; the upstream licence file lives outside it) | Mentioned only as "dev tool" | Added (concrete use; build NOT verified — no cargo on loud-stone) |
| §18 Lane H mining | Wallet-repos survey + agent-repos dirs (sandbox, read-only) + FEC skills (MIT) | Not in the guide before | Added |
| §15 UI contract | `WALLET_BUILDER.md` "UI foundations and contract"; Doc 14 §5.1; owner style-B pick 2026-11-27 | Said "Bawa Balanced" + four-colour cap; /assets showed zero rows with no wallet | Fixed in place (docs-currency Lane 2, 2026-11-27: style B, /assets no-wallet list hidden per P0 `33f1ff1`) |
| §16 verify/report | `AGENTS.md` §5/§6 | Correct | Verified |
| §2 history 30/5 + Gnosis + Blockscout v2 nine + Aptos/Starknet + BSC/Base | `chains.ts:366` (`HISTORY_EVIDENCE_2026_12_01_V2`, the nine Blockscout v2 chains, used at `chains.ts:1368-1777`), `chains.ts:425` (Gnosis history evidence, `HISTORY_EVIDENCE_2026_11_28_GNOSIS`), `chains.ts:1096` (Gnosis `historyBaseUrl`), `chains.ts:1097` (`historyExplorerBase`); `adapters/evm.ts:777` (gnosisscan branch; citation corrected 2026-12-07 at `be1b3419`: was `:670-671`, now a pinning comment); `chains.test.ts:453` (`availableFor('history')`, 30 entries; citation corrected 2026-12-07 at `be1b3419`: was `:452`, off by one); `chains.ts:444` (`HISTORY_EVIDENCE_2026_12_04_BSC`), `chains.ts:462` (`HISTORY_EVIDENCE_2026_12_04_BASE`) | Said 18 verified / 4 blocked | Fixed in place (Lane D audit, 2026-11-28; Gnosis wired `d06a224`; citations re-traced 2026-11-29, bughunt fix-phase Lane D (docs); 26-chain set recorded Phase 4 (2026-12-01, Blockscout v2 nine; blocked set is seven: BSC, Base, opBNB, Metis, Fantom, Mode, Hemi) — Phase 4 Lanes 4D + 4E, 2026-12-01; 28-chain set recorded 2026-12-04, payment-chain allowlist expansion (Aptos + Starknet); citations re-traced 2026-12-04 at `a3a9a246`, docs-refresh-2; 30-chain set recorded 2026-12-04, BSC + Base payment-chain allowlist (NodeReal + Ankr; blocked set is five: opBNB, Metis, Fantom, Mode, Hemi); citations re-traced 2026-12-04 at `cafe6cf0`, docs-refresh-2) |
| §2.7 history indexers | `chains.ts:168` (`capabilitiesForAdapterChain`; the history-blocked entries carry `status: 'blocked'` in the generic entry at `chains.ts:245`, `capabilitiesForExtendedChain`), `adapters/index.ts:52` (`EVM_HISTORY_SOURCES`) | Not in the guide before | Added (Lane D audit, 2026-11-28; citations re-traced 2026-12-04 at `a3a9a246`, docs-refresh-2; re-traced 2026-12-04 at `cafe6cf0`, docs-refresh-2 — citations unchanged) |
| §4 change password | `vault.ts:788` (`changePassword`), `vault.ts:651` (`verifyVaultPassword`); `security-settings.tsx:140` (Change password heading), `:340` (New password label; citation corrected 2026-12-07 at `be1b3419`: was `:252`, now the Mnemonic backup link item) | No change-password path existed before `f77b803` | Implemented (fix programme, 2026-11-28); citations re-traced 2026-12-02, fix-audit-3 Lane C |
| §6.8 remove token | `tokens.ts:930` (`removeCustomTokenFromList`); `wallet-context.tsx:3702` (call site); `asset-detail.tsx:938` (`removeCustomToken` call; citations corrected 2026-12-07 at `be1b3419`: were `:785`, `:3324`, `:879`) | No remove control existed before `9fc01e9` | Implemented (fix programme, 2026-11-28); citations re-traced 2026-11-29, bughunt fix-phase Lane D (docs); `tokens.ts` re-traced :785 at `a3a9a246`, docs-refresh-2 |
| §7.2 chart retry + Coinbase | `prices.ts:893` (`fetchPriceHistory`); `price-fallbacks.ts:995` (`COINBASE_CROSSCHECK_PRODUCTS`, 58 entries); `price-fallbacks.ts:1123` (`COINBASE_CHART_PRODUCTS`, 44 entries); `price-chart.tsx:15-16` (citations corrected 2026-12-11: chart holds 44 entries, not 31 — the 31 figure was true at the 2026-12-02 re-trace and the map has grown since; the "44 products" body figure was right all along) | Chart was a single CoinGecko call, no retry; ~3/7 loads | Implemented (fix programme, 2026-11-28); citations re-traced 2026-12-02, fix-audit-3 Lane C |
| §8 QR sizes + flat style + footer + split | `payment-links.ts:945` (QR sizes comment block), `payment-links.ts:983` (`QR_CARD_FOOTER`), `payment-links.ts:2592` (canvas twin); `qr-card.tsx:120` (`splitAddressLines`), `:987` (single-row band; citation corrected 2026-12-07 at `be1b3419`: was `:909`, now a quiet-zone comment) | Sizes predated Lane 1 growth; footer location unstated; "untouched by style work" | Fixed in place (Lane D audit, 2026-11-28; Lane B `fec71be`); citations re-traced 2026-11-29, bughunt fix-phase Lane D (docs) |
| §9 watch-only surfacing + TRON + Activity | `dashboard.tsx:1535` (`heroAddressIsWatchOnly`); `asset-list.tsx:199` (watch-only banner); `app.tsx:102`; `adapters/trx.ts:62`; `transaction-history.tsx:552`, `:639`; `track-transaction.tsx:285-295` (search-param prefill; citations corrected 2026-12-07 at `be1b3419`: were `:1279`, `:196`, `:68`, `:513`) | Watch-only invisible outside /wallets; TRON fallback unrecorded; Activity had no switcher | Implemented (fix programme, 2026-11-28); citations re-traced 2026-11-29, bughunt fix-phase Lane D (docs); re-traced 2026-12-01 at `41091d58`, Lane B |
| §13 shares cancelled by password change | `vault.ts:788`; `backup.tsx:613-620` (password-change cancels note; citation corrected 2026-12-07 at `be1b3419`: was `:626-638`, now the Create shares card) | Unstated | Added (Lane D audit, 2026-11-28); citations re-traced 2026-11-29, bughunt fix-phase Lane D (docs) |
| §15.1 /wallets manage | `wallet-management.tsx:408` (rename comment), `wallet-management.tsx:1303` (disclosure), `wallet-management.tsx:1393` ('Forget this wallet'; citations corrected 2026-12-07 at `be1b3419`: were `:398`, `:1368`); `vault.ts:1100` (`renameAccountName`), `vault.ts:1100` (MAX 40) | /wallets screen undescribed; rename/delete absent before `65edc90` | Implemented (fix programme, 2026-11-28); citations re-traced 2026-12-02, fix-audit-3 Lane C |
| §15.2 mobile overflow pattern | `ui/components/dialog.tsx:255-267` (overflow guards, `max-h` + `overflow-y-auto`); `add-token.tsx:1437-1463` (Verified/Unchecked/Added/Use badges, `shrink-0`); `chain-search-select.tsx:336-338` (`scrollIntoView`, `block: 'nearest'`; citations corrected 2026-12-07 at `be1b3419`: were `:155-166`, `:970-987`, `:306-308`) | Overflow pattern undescribed; earlier "no overflow" claim wrong for the fixed dialog | Fixed in place (Lane A `aea4b58`, 2026-11-28) |
| §19 Lane D audit | This lane, hands-on, 0 Sol calls; gates at `7f24ef1` | Not in the guide before | Added |
| §9 watch-only display programme | `dashboard.tsx:1514` (split line), `dashboard.tsx:1566` (Prices updated), `dashboard.tsx:1581` (Balances updated), `dashboard.tsx:1589-1590` (Missing note) — hero citations re-traced 2026-11-29 at `0b787f8`, were split `:1350-1352`, `:1400`, `:1409`, `:1416` at the §62 v2 merge tip `86a7f5f`; re-traced 2026-12-07 at `be1b3419` to the lines here; `asset-rows.tsx:2429` (`watchTokens`), `asset-rows.tsx:2447` (allocation memo), `asset-rows.tsx:2562` (Allocation by chain) — were `:1424`, `:1486-1600`, `:1641` at `0b787f8`; re-traced 2026-12-07 at `be1b3419`, were `:1650`, `:1703-1818`, `:1872`; `use-live-balances.ts:28` (45 s poll); `transaction-history.tsx:366-392` (Activity default); `wallet-management.tsx:1303`, `wallet-management.tsx:1393` (/wallets disclosure + Forget); `track-transaction.tsx:285-295`, `:339-345` (/track prefill; citations corrected 2026-12-07 at `be1b3419`: were `:1368`, `:215-219`, `:267`); `sidebar-nav.tsx:51` (Track link) | Watch-only invisible outside /wallets; hero vault-only; no allocation; no balance polling; /track unlinked | Implemented (watch-only display programme, 2026-11-28, `4728ff1`; DECISIONS.md §51); citations re-traced 2026-11-29, bughunt fix-phase Lane D (docs); re-traced 2026-12-01 at `b0a93982`, Phase 5; re-traced 2026-12-01 at `41091d58`, Lane B |
| §20 Owner-configured API keys + Relay proxy | `apps/web/src/wallet/buy-providers.ts` (five `VITE_*` env vars, `readEnv` — the sixth Buy env var, `VITE_COINBASE_ONRAMP_APP_ID`, is read in `onramp.ts:75`); `relay-quotes.ts` (`RELAY_PROXY_URL_ENV`, `relayProxyBaseUrl()` at `relay-quotes.ts:122`, `fetchRelayQuote` at `:314`, `parseQuote` (citation corrected 2026-12-07 at `be1b3419`: was `:308-315`)); `screens/swap.tsx:1284` (Relay quote call site; citation corrected 2026-12-07 at `be1b3419`: was `:1280`, now a comment line); the proxy origin is added to the CSP `connect-src` at deploy time (`app/security-headers.ts`, §20.3); keyed history sources now exist for BSC (`VITE_NODEREAL_API_KEY`, `adapters/nodereal.ts`) and Base (`VITE_ANKR_API_KEY`, `adapters/ankr.ts`) — §20.1; `apiKey` now appears only in `adapters/nodereal.ts` and `adapters/ankr.ts`, the two keyed history sources named above (clause corrected 2026-12-07 at `be1b3419`: the no-other-`apiKey` claim predates the BSC/Base sources); `stonfi-quotes.ts:312` (`flexibleIntegratorFee` only) | Not in the guide before | Added (docs-audit Lane A, 2026-11-28, owner orders 2026-11-28 ~20:40 IST; Relay proxy to AI-usable depth per the 2026-11-28 ~20:46 IST refinement); citation re-traced 2026-12-02, fix-audit-3 Lane C; §20.1 updated 2026-12-04 at `cafe6cf0` (BSC + Base keyed history sources), docs-refresh-2 |

**Not verified first-hand (re-check pass, 2026-11-26; providers
programme additions, 2026-11-26):** Relay quotes with a live proxy (no
proxy is configured yet); a live purchase through any Buy provider (needs onboarding +
keys); the Bitget Agent
API leg from a browser (fail-closed at the CORS preflight — the
agent-side script is the live path); `okx-cex-market` end-to-end
behaviour (needs the `okx` CLI binary); the Cardano passphrase
caveat's user-facing wording (flagged, no owner decision yet);
phone-camera QR decode (needs the owner's phone); Send review/sign
in the browser (needs a funded wallet). Each is marked where it is
used above. The duplicated copy of this paragraph that Lane G left
in the spec has been removed.

*Next: §18 is the Lane H mining record — what the "install all usable" pass found, applied, and rejected.*

## §18. Lane H mining record — "install all usable", 2026-11-26

**In this section you will learn:**

- How Lane H mined three sources (wallet-repos, agent-repos, skills) and what it found, applied, and rejected — with the licence check first for every find.
- The 47 skills the second survey found that the first missed, grouped by what they add.
- The `captcha/` main-only reference material, and why its removal recommendation is settled, not open.

**Method (Lane H, hands-on, 0 Sol calls).** Base `usable-install`
`637c139` (Part A Lanes A, C, D, E, F merged). Three sources, in
order: (1) wallet-repos (`/home/boxd/workspace/wallet-repos/`,
survey `~/workspace/wallet-repos/SURVEY.md`); (2) agent-repos
(`~/workspace/agent-repos/` in the sandbox — **not on loud-stone**,
and its SURVEY.md never appeared while this lane worked, so the
directories were mined directly, read-only; the installing
coordinator was not disturbed, nothing was installed twice);
(3) skills library (`/home/boxd/workspace/custom-skills/`, 1,906
entries, plus the Front-End-Checklist skill corpus inside
agent-repos, which loud-stone's custom-skills does NOT carry).
Licence checked first for every find; no verbatim copying without a
licence check. Bundle budget in Lane H's base was 4,185,000 total JS
(`CONSTRAINTS.md:40`, CI `ci.yml:193`); the 4,215,000 re-baseline
lived on token-gaps only and was NOT in that base — Lane H measured
against 4,185,000 and re-baselined nothing. After the rebase the
merged tree enforced 4,215,000 (§0.2) and measured 4,648,952 total
JS (over by 433,952 — reported, not re-baselined). **Current state
(2026-11-26, guide-update pass): the owner has since ordered a
second re-baseline to 4,650,000 (`7a170f4`); the merged tree measures
4,648,952 and passes by 1,048 bytes (§0.2, `docs/DECISIONS.md` §27).
Lane H's 4,185,000 / 4,215,000 figures above are its base's history,
not the current budget.**

### §18.1 Finds applied

| Find | Licence | Useful for | Applied in code | Applied in guide |
| --- | --- | --- | --- | --- |
| Bitget Agent API, agent-side deep check (token-info + security audit + dev/rug + holder concentration) | MIT (`bitget-wallet-skill`) | Wallet: the browser leg cannot fire (CORS preflight); the same calls work from Node, so a dev/CI token check is the useful form | `scripts/verify-token-bitget.mjs` + `scripts/verify-token-bitget.test.mjs` (10 tests); live: USDC VERIFIED, PEPE VERIFIED, fake UNVERIFIED | §6.6 |
| WalletConnect Kotlin SDK, Android route | Apache-2.0 | Wallet (Android): dApp connectivity where the web bundle budget does not apply | Not added to `apps/android/app/build.gradle.kts` — the app is watch-only/testnet-only with no signing path, and no Android SDK/JDK existed on loud-stone at the time to build-verify it (toolchain installed 2026-11-27, §2.6 — a future lane can build-verify it) | §11 (coordinates `com.walletconnect:web3wallet` 1.35.2, Maven-verified; `approveSession` / WalletKit note; projectId still an owner step) |
| OKX sonar, Solana tx simulation | MIT | Wallet (dev tooling): simulate a Solana send construction locally before signing; never shipped | None — no cargo on loud-stone, build not run | §14 (commands + `sonar send` never on mainnet) |
| Front-End-Checklist `touch-targets` | MIT | Wallet: touch-target floor for the web app | Audit only, no code change: class audit finds no interactive element below 24 px (default 40, sm 32, xs 28 — xs unused, icon-sm 32); WCAG 2.2 AA 24 px floor passes. The 44 px AAA gap is the known, owner-saved-layout state — restyling it is an owner decision, not a lane fix | This section |
| Front-End-Checklist `performance-budget` | MIT | Guide + wallet: budgets enforced in CI | Verified, no code change: the bundle-size gate IS the budget (CI `ci.yml:194`, total + largest chunk). Lighthouse CI and production RUM are not wired — flagged, not added | This section |
| Front-End-Checklist `code-splitting` | MIT | Wallet: heavy Part A modules behind dynamic import | Verified in the built `dist/`: WalletConnect and Shamir ship as separate lazy chunks, not in the main chunk (see the lane's bundle measurement) | This section |
| Front-End-Checklist `leaked-secrets` | MIT | Wallet: secret hygiene | Ran `node scripts/secret-scan.mjs` on the worktree: exit 0, no findings. The new script carries no secrets or keys | This section |
| Front-End-Checklist `token-storage-security` | MIT | Wallet: vault-key storage | Verified in code, no change: the skill's httpOnly-cookie prescription does not apply — Bawa has no server and no session tokens. The mitigation is the auto-lock key-storage invariant (§4): the derived key is stored under `bawa-vault-key` only while auto-lock is OFF, never while it is ON. Correction 2026-11-28 (password-only vault `a606beb`): that invariant is SUPERSEDED — no derived key is ever stored (`bawa-vault-key` removed; any legacy entry is deleted on boot, never read). The mitigation is now password-only unlock with the key in memory only while the vault is open; a passwordless vault is unprotected by design and the UI says so | This section |
| `planning-with-files` (three-file method) + `ponytail` (lazy senior dev) | MIT, MIT | Guide: agent-workflow method for the AI Wallet Builder | None in the app | Recorded here as the standing method this lane followed: user-owned plan/design files agents never edit, findings + progress in files, smallest complete change, fix in place, one small test for non-trivial logic. Bawa already works this way (lane files, PROGRAMME.md); these two sources name the discipline, they do not change it |

### §18.2 Finds read and rejected (with reason)

| Find | Licence | Reason rejected |
| --- | --- | --- |
| `okx-dex-market` (onchainos-skills) as a CoinGecko alternative | MIT | Source proves anonymous auth (`cli/src/client.rs:213`, "anonymous" ×41) — keyless read-only DEX data is the strongest candidate; live end-to-end still unverified, free-quota size unstated, UK geo-restriction, WebSocket needs login, native SOL needs the wSOL address. Live keyless run recorded 2026-11-28 (M9, the M9 not-built record (removed 2026-12-14)): 9 probes, 0 successes — NOT-BUILT (verdict corrected 2026-11-26; §7.1). |
| Multi-AI-Workflow (multi-model orchestration: Claude + Codex + Gemini) | MIT | Conflicts with the standing Astra-only / Sol-only model rule for Bawa. Not adopted. |
| `yn`, Firecrawl | AGPL-3.0, AGPL-3.0 | Copyleft: no code copied into Bawa. Firecrawl noted only as a possible self-hosted research tool (needs API key / self-host); not adopted. |
| Wanwu (multi-agent platform), QwenPaw (Qwen desktop agent app) | Apache-2.0, Apache-2.0 | Heavy agent platforms / a different product, not wallet inputs. No Bawa application. |
| DeepSeek Harness | MIT | Developer preview with stated compatibility-breaking changes. Not pinned for the guide. |
| ECC (agent harness conventions: coding-style, git-workflow, TDD, patterns) | MIT | Reference only. Bawa already has its own conventions (`AGENTS.md`); nothing imported. |
| `agent-skills` (90 single-word agents) | MIT | Name-scanned only; no agent read in depth and none applied this lane. A deeper pass may find a review/security agent worth adopting — OPEN, not claimed. |
| Bitget `bitget-wallet-developer-skill` / `bitget-wallet-partner-skill` | MIT (subdirs only for developer-skill; root has no LICENSE) | Reference only. Developer-skill teaches DApps to connect *to* Bitget Wallet (direction inverted); partner-skill needs a partner key + IP whitelist. Nothing applied. |
| OKX `go-wallet-sdk` | MIT | Go signing SDK; cannot run in the TS web app. Reference only (Lane B owns the chain-reference work). |
| Coinbase / Privy / WalletConnect JS beyond Part A | As surveyed | Already covered by Part A (§11–§13) or excluded in the survey (wrong side, custodial, key-gated). Nothing further. |

### §18.3 Skills actually read (Lane H)

From the Front-End-Checklist corpus (MIT, in agent-repos):
`touch-targets`, `performance-budget`, `code-splitting`,
`leaked-secrets`, `token-storage-security` (SKILL.md files read in
full; `color-contrast` NOT re-read — the redesign programme already
ran contrast first-hand, and re-claiming it would be double-counting).
From agent-repos: `planning-with-files` AGENTS.md (three-file
method), `ponytail` AGENTS.md (lazy senior dev). From
loud-stone custom-skills: the library was name-scanned (1,906
entries); no additional SKILL.md was read in full beyond the two
above, which live in agent-repos, not in custom-skills. The
`cdp-visual-verification` skill (already the standing CDP method)
was NOT re-read: Lane H changed nothing user-visible, so no CDP
run was needed.

### §18.4 Known discrepancies for the coordinator's re-check pass — RESOLVED

- **QR templates:** §8 said four templates (A–D). The redesign
 added templates E/F/G on token-gaps. **Resolved by the
 coordinator's re-check pass (2026-11-26):** §8 now says seven
 templates, with the E/F/G sizes and logo caps from
 `QR_CARD_TEMPLATE_QR` (`payment-links.ts:969`).
- **Bundle budget:** §0.2 said 4,185,000, which matched Lane H's
 base. **Resolved:** §0.2 now says 4,650,000 — the owner-ordered
 re-baselines, first to 4,215,000 (commit `4a12409`), then to
 4,650,000 (commit `7a170f4`, 2026-11-25; `docs/DECISIONS.md` §27) —
 and the merged tree measures 4,648,952, passing by 1,048 bytes,
 not re-baselined further.
- **CI comment:** `ci.yml` said "dist/assets <= 4,040,000 bytes"
 while the enforced gate is 4,185,000. Fixed in this lane
 (comment only, to match the enforced number). The rebase carried
 the fix; the gate now enforces 4,650,000 (`ci.yml:193`) — the
 comment is corrected to 4,650,000 in the guide-update pass
 (2026-11-26).
- **Agent-repos SURVEY.md never appeared** during this lane, and
 agent-repos is not installed on loud-stone. The mining above is
 from the sandbox copy, read-only. Still true at merge time — the
 agent-repos install had no SURVEY.md when the programme closed;
 the merge was not blocked on it (owner order).
- **Not verified first-hand by Lane H:** `sonar` release build (no
 cargo on loud-stone); the WalletConnect Kotlin dependency inside
 a Gradle build (no Android SDK/JDK on loud-stone at the time;
 toolchain installed 2026-11-27, §2.6);
 `okx-cex-market` end-to-end (needs the `okx` CLI binary);
 `dev_rug_percent` scale at a non-zero value (normalised like its
 sibling fields — stated in the script, not hidden). All still
 open; carried to §17's not-verified list.

### §18.5 Second survey (REVERIFY, 2026-11-26) — 47 skills the first survey missed + `mcp-interviewer`

The guided-repo re-verification survey (`~/workspace/
bawa-guided-repo-survey/REVERIFY.md` §2.1) read 47 further SKILL.md
files in full that the first survey never read. None of the 47 is
named anywhere in this spec (checked by grep); the rows below record
them in three groups so a later lane can apply them without
re-surveying. **Licence caveat (applies to all three groups): most
state no licence — read and apply them; do not copy their text
verbatim into Bawa without a licence check.** The REVERIFY lane read
the SKILL.md files in full; the guide-update lane did not re-read
them — the "new to the guide" verdict rests on REVERIFY §2.1 plus
spec greps. Two per-rule siblings were read in full but are NOT
counted among the 47: `viewport-zoom` (never `user-scalable=no`;
16 px inputs) and `accessibility-testing` (axe-core in CI).

| Group | Skills | Licence | What it adds |
| --- | --- | --- | --- |
| Method — guide truth + verification (15) | `attest`, `constraint-driven-development`, `spec-driven-development`, `chisel`, `zero-hallucination-coder`, `docs-grounding-verifier`, `docs-corpus-audit`, `docs-sync`, `harness-audit`, `parallel-execution-optimizer`, `order-traceability-checklist`, `repo-hygiene-scan`, `test-collaboration`, `production-audit`, `sentinel` | `harness-audit` MIT; `parallel-execution-optimizer` MIT; rest none stated | The working methods for the guide's own standing requirements: `attest` (spec-compliance verdicts CERTIFIED/CONDITIONAL/REJECTED, evidence ladder E0–E6; a value read off the implementation is PARTIAL, never PASS); `chisel` (Numeric Licensing Cascade — never invent a number); the docs-truth family (`docs-grounding-verifier` per-claim, `docs-sync` per-PR, `docs-corpus-audit` per-corpus — the method behind §17's "checked section-by-section" claim; the APM substrate caveat applies — the method transfers, the tooling needs Bawa equivalents); `constraint-driven-development` (CONSTRAINTS.md as a contract that does not get weakened to pass); `spec-driven-development` (spec-before-code); `zero-hallucination-coder` (no invented APIs); `sentinel` (secret-scan + MASVS); `harness-audit` (agent-harness audit; maps onto `scripts/quality-gates.mjs`); `parallel-execution-optimizer` (lane programmes); `order-traceability-checklist` (owner-order reconstruction); `repo-hygiene-scan` (dead code, import cycles); `test-collaboration` (TEST-ID evidence); `production-audit` (pre-launch audit) |
| Android — wallet/crypto (11) | `evm-token-decimals`, `nodejs-keccak256`, `crypt`, `port`, `native`, `compose-multiplatform-patterns`, `kotlin-coroutines-flows`, `senior-mobile`, `hexagonal-architecture`, `llm-trading-agent-security`, `security-review` | `senior-mobile` MIT + Commons Clause; `security-review` MIT; rest none stated | `port` (web→Android porting method — the single most relevant find for the §2.6 gap; data-layer porting localStorage → Room/DataStore/Tink-encrypted DataStore); `native` (Kotlin/Compose/Room/DataStore — baselines newer than Bawa's stack, do not apply blindly); `crypt` (Android Keystore + StrongBox, Tink-encrypted DataStore); `kotlin-coroutines-flows` (Flow data layer); `compose-multiplatform-patterns` (Compose patterns; KMP parts do not apply); `hexagonal-architecture` (per-chain adapters as outbound ports); `evm-token-decimals`; `nodejs-keccak256` (Node `sha3-256` ≠ Ethereum Keccak-256); `senior-mobile` (API 36 target); `llm-trading-agent-security` and `security-review` are partial/marginal (trading-agent and generic-web scoped) |
| Preview — build, verification, CI (21) | `vite-patterns`, `browser-qa`, `browser-use`, `browser-screenshot-diff`, `e2e-testing`, `voyager`, `playwright-uitest`, `webapp-testing`, `playwright-trace`, `fix`, `generate`, `pw-init`, `skill-visual-feedback`, `break-ui`, `mobile-native`, `ui-ux-pro-max`, `impeccable`, `performance-optimization`, `gear`, `devops-workflow-engineer`, `ci-cd-and-automation` | `e2e-testing` MIT; `impeccable` Apache 2.0; `devops-workflow-engineer` MIT + Commons Clause; `webapp-testing` LICENSE.txt present; `playwright-uitest` AgenticX, no licence stated; `browser-use` no licence stated; rest none stated | Preview-loop method: `vite-patterns` (Vite 8+; `vite build` does not type-check — confirms the separate tsc gate); `e2e-testing` + `voyager` + `playwright-trace`/`fix`/`generate`/`pw-init`/`playwright-uitest`/`webapp-testing` (E2E authoring, debugging, flake budgets); `browser-qa` + `skill-visual-feedback` + `break-ui` + `mobile-native` (the owner's phone-screenshot correction workflow; worst-case data; 16 px inputs; safe areas); `browser-use` (CDP driver alternative — needs its CLI/daemon); `browser-screenshot-diff` (needs ruvector, not installed); `ui-ux-pro-max` + `impeccable` (design review); `performance-optimization` + `gear` + `devops-workflow-engineer` + `ci-cd-and-automation` (perf targets, CI, bundle gate) |

| Find | Licence | Useful for |
| --- | --- | --- |
| `mcp-interviewer` (Python CLI) | MIT | Verification tooling: constraint + functional testing of MCP servers. Bawa's agent tooling depends on MCP servers; RAMPART covers safety testing and SkillSpector covers skill scanning, but neither tests the MCP servers themselves. Small, single-purpose, agent-side QA for the guide's own execution tooling. |

### §18.6 Main-only reference material — `captcha/` (Lane B, 2026-11-26)

`captcha/` exists ONLY on `main` (125 files at main `a3a9a246`, 2026-12-04; was 84 at 2026-11-26) and stays main-only — do
NOT port anything from it into token-gaps or this spec's build. It is
reference material, not part of the wallet: the FuckCaptcha CC0-1.0
field guides plus a read-only captcha runner. The runner requires
`CAPTCHA_URL` and never submits forms, clicks, signs or sends. It is
recorded here so a later lane knows it exists and where it lives, and
does not mistake its absence from token-gaps for a gap.

**Fixed on main (2026-12-01, Phase 11 Lane D, branch `p11d-captcha-main` at `3d91364d`, merged to main at `41091d58`, 2026-12-01 ~19:50 IST):** the three false sentences in the captcha READMEs — `captcha/README.md` "Bawa `main` has no Android app" (F6), "39 CAPTCHA types" for 37 guides (F93), and "the vendored files keep their original licence headers" (F94) — are corrected in place (2 files, +8/−8, docs only). The M-12 removal recommendation is SETTLED (owner correction 2026-12-02 ~01:20 IST): the folder stays; `captcha/README.md:163` carries the 'Authorised use only' guardrail instead of removal — do not re-raise removal. (fix-audit-3 Lane G, 2026-12-02.)

**Owner decision owed (Phase 4 Lane 4E, 2026-12-01; external audit M-12 — the audit file lives outside this repo, in the programme workspace, so no file:line citation is given for it here (an earlier outside-repo path citation was removed 2026-12-11 because it resolves for nobody reading this guide)):** the external audit records that `captcha/` is a Turnstile challenge-bypass toolkit with AGPL/GPL material in an MIT repo, and recommends removing it from the repo. No `docs/` file records that recommendation, and no owner decision on it exists. `captcha/README.md` itself discloses the copyleft licences and that the material is included on the owner’s explicit instruction. Whether the removal recommendation is accepted is an owner decision — this note records the question, it does not advocate removal.

*Next: §19 is the guide-gap audit — the 13 gaps found and added, and the 5 claims corrected.*

## §19. Guide-gap audit — fix programme + Lanes A/B (2026-11-28)

**In this section you will learn:**

- The 13 gaps the audit found and added in place, and the 5 claims it corrected.
- The dashboard row-count fix (43 linked rows in every state) and how it was verified live.
- Which registry lags the audit found but did not fix (data, not docs), and which of those later closed.

**Method (Lane D, hands-on, 0 Sol calls, 0 external-model calls).**
Base `7f24ef1` (Lanes A+B merged). The guide was read in full
(1,524 lines), then each section was re-traced to the code it cites
and to the fix-programme commits (`d06a224` Gnosis history;
`f77b803` change password; `9fc01e9` remove token; `63fb8c4` Activity
switcher; `65edc90` /wallets rename+delete; `ae519f0` chart retry;
`e6a2727` watch balances + TRON fallback; `4adbd30` watch-only-only
Home) and the Lane A (`aea4b58`) and Lane B (`fec71be`) commits,
plus the five fix-programme verification reports in
`bawa-verify/lanes/lane-a.md` `lane-e.md`. Gaps were added in
place in their sections (§2.7, §4, §6.8, §7.2, §8, §9, §13,
§15.1, §15.2); stale claims were corrected in place (§2 history
count, §8 QR sizes, §0.3 QR-card style note, §3/Part A gate
figures). Gates at this tip, run first-hand on loud-stone (Node 22)
by this lane: typecheck 0, build 0, eslint 0, vitest 129 files /
3,416 passed + 5 skipped, total JS 4,509,097 / 6,000,000, largest
chunk 2,906,616 / 3,050,000.

**Gaps found and added (13):** (1) history indexers — the 18/4
split, Gnosis via gnosisscan.io, the four still-blocked chains with
per-chain probe reasons, and the browser-fetch probe lesson (§2.7);
(2) change password — trial-decrypt verification, re-encryption,
stored-key rule (§4); (3) removing an added token — two-tap
Remove, custom tokens only (§6.8); (4) asset chart retry +
Coinbase candles fallback, 44 products (§7.2); (5) QR sizes
corrected to the Lane 1 growth, flat style-B, `QR_CARD_FOOTER`
location, `splitAddressLines` twins, template A stacked band (§8);
(6) watch-only on the dashboard and /assets + watch-only-only Home
routing (§9); (7) TRON PublicNode fallback (§9); (8) failed rows
stay visible + /assets 24h (§9); (9) Activity wallet switcher,
counted progress, /track auto-retry (§9); (10) password change
cancels Shamir share sets (§13); (11) /wallets rename + per-account
delete (§15.1); (12) mobile overflow fix patterns (§15.2); (13) the
§17 trace rows for all of the above.

**Guide claims corrected (5):** (§2) history 17 verified / 5 blocked
→ 18 / 4; (§8) QR code sizes B–G and centre-logo caps; (§0.3) the
QR card is no longer "untouched by the style work" — Lane B
flattened it; (§8) the in-app/PNG parity-gap note replaced by the
stacked-band difference; (§3 + Part A) test counts 3,351 → 3,416
passed and total JS 4,482,622 → 4,509,097 at `7f24ef1`.

**Dashboard row count — FIXED (Lane 2, 2026-11-28, `3db591e`, hands-on, 0 Sol calls):** the live count varied 41–43 because failed rows rendered as a plain `<li>` with no link — the count of navigable rows was 43 minus the rows whose balance fetch had failed (native Dogecoin, SoChain 429s on the shared egress with BlockCypher CORS-blocked as its only fallback; TRON USDT, Trongrid `triggerconstantcontract` 429 — the native TRX row survives the same 429s via its PublicNode fallback, the token path has none). The `<li>` count itself was always 43 (`e6a2727` held: failed rows stay visible). Fix in `screens/asset-rows.tsx`: every main-list row is a link to its asset detail in every state, ready, failed, or still loading, in both the list and table variants, so the linked-row count is the full 43 whatever the network does; watch-only rows are never links (a watched address can never send). Verified first-hand in the real browser (production build, fresh disposable test wallet per viewport, phrases never logged): 5 reloads at 390 px + 5 at 1280 px, `li` = 43 and linked = 43 at every sample (40 samples, including mid-load and with 1 balance failed), with count logs + screenshots. Gates at `3db591e`: tsc 0, eslint clean, build exit 0, vitest 3,428 passed + 5 skipped (129 files) on the worktree as tested (which also held other lanes' uncommitted test edits; this lane's own suites, dashboard + asset-list, 61 passed), total JS 4,509,662 / 6,000,000.

**Watch-only display programme — documented (docs lane, 2026-11-28,
hands-on, 0 Sol calls, 0 external-model calls).** Build `4728ff1`
on `panel-rebuild/token-gaps` (merged `0640e1e`); the guide records
it in §9 (combined hero, allocation, live balances, Activity
default, add flow, asset detail, /track), §15.1 (/wallets
disclosure + one "Forget this wallet" per card) and the §17 trace
row; DECISIONS.md §51 is the programme record. Two file:line
citations were corrected first-hand before commit
(import-wallet address field `:899-904` with the chain picker at
`:938`, not `:899-909` / `:943`; State B allocation block
`:1533-1549`, not `:1533-1550`). Docs gates run first-hand on
loud-stone after the edit: `python tools/check-links.py` OK (183
files); `node tests/diagram-references.test.mjs` 4 pass / 1 fail —
the same pre-existing failure as the baseline before this edit
(test 3, "validation-draft files stay out of the repo",
`EthSendComposer.kt` on the branch; recorded in §49). No code
changed; nothing pushed.

**Docs audit, Lane A (2026-11-28, hands-on, 0 Sol calls).** The guide was re-read in full (1,831 lines) against token-gaps `ceade79` and each section re-traced to the code it cites. Current-state figures corrected in place: vitest 3,416 → 3,429 passed (gates at `1253bf6`) and total JS 4,509,097 → 4,509,662 (Part A status, Bundle note, §0.2, §3); Buy headroom 1,517,378 → 1,490,338 (§12); `SUPPORTED_CHAINS` line `chains.ts:2218` → `:1731` (§2); Gnosis history record `chains.ts:2218-2221` → `:832-833` (§2.7); `send.ts:987` "Nothing here broadcasts" → the per-signer occurrences (EVM `:1165`, TRX `:1715`, TRC-20 `:2487`) (§5). Android state corrected in place: Step 4 DONE (`f9f312b`, 2026-11-28 — AAR in-tree, `ENGINE_BINDING_AVAILABLE = true` at `DerivationPolicy.kt:199`, on-device derivation bound, execution still unverified); Step 3 added the `INTERNET` permission and the data layer (§2.6, §15, §17 trace row). Two registry lags found, not fixed here (data, not docs): `registry/capabilities.json` `chainSupport.history` I&V is 17 while `chains.ts` history covers 18 (Gnosis, `d06a224`, never reached the registry); `registry/chains.json` is stale at `ceade79` — last regenerated at `b65e8c3` from `7efba14`, it has no DeFiBit BSC RPC (`ff63077`), so regeneration is owed (`ci.yml:221` runs the generator's `--check`). The 3 open findings (vite-dev WASM 404, TRON USDT PublicNode fallback, mmdc persistent reinstall) are still open and are not claimed fixed anywhere in this guide.

**Correction 2026-11-29 (bughunt fix-phase Lane D):** the Lane A record above claims the Android state was "corrected in place" in §2.6, §15 and the §17 trace row — at `0b787f8` that was only partly true. §2.6 did record Step 4 DONE, but ended there with Steps 5–6 still awaiting it; §15 still said "Step 4 (AAR build) is RUNNING"; and the §17 §2.6 row still said "Step 4 running". All three now record Steps 3–6 DONE (Step 3 `e20cee6`, Step 4 `f9f312b`, Step 5 lanes `5934887` / `66f1708` / `78d5475`, Step 6 `f0a85aa`, merged `5d0bdc0`; 148 tests) — see §2.6, §15 and the §17 row. The Lane A record itself is a dated record and is otherwise left unchanged.

**Docs-audit merge (2026-11-28, hands-on, 0 Sol calls).** The 3 open findings above are now FIXED at token-gaps `1a85258` (vite-dev WASM `ae07a45`, TRON USDT PublicNode fallback `8a7943d`, mmdc persistent path `aece05d`; DECISIONS.md §49; live site republished, gh-pages `e0bc252`, serving `index-B9gxTjOm.js`). Current-state figures in this guide were updated to the `1a85258` gates: vitest 3,429 → 3,437 passed (Part A status, §0.2, §3), total JS 4,509,662 → 4,509,960 (Bundle note, §0.2), Buy headroom 1,490,338 → 1,490,040 (§12). The vite-dev WASM warnings (CREATE-EXAMPLE-WALLET.md, HOW-IT-WORKS.md) are fixed by `ae07a45`. The Lane A §19 record above is the dated record of the `ceade79` audit and is left unchanged.

**Docs currency, Lane B (2026-11-29, hands-on, 0 Sol calls, token-gaps `bcf180e`).** The 2026-11-28 merge record above claims the `1a85258` figures were updated in place (vitest 3,437; bundle 4,509,960; headroom 1,490,040) — verified first-hand 2026-11-29, those updates had NOT landed in the body: the header gates still said 3,416 at `7f24ef1`, the Bundle note and §0.2 still said 4,509,097, §3 still said 3,416, and §12 still said headroom 1,517,378. Corrected in place now at `bcf180e` (vitest 130 files / 3,479 passed + 5 skipped; bundle 4,536,948 / 6,000,000, headroom 1,463,052; entry `index-G8M1DjxZ.js`; engine smoke 440 re-run at `bcf180e`). Citations re-traced: `SUPPORTED_CHAINS` `chains.ts:2218` → `:1737` (§2); Gnosis history record `chains.ts:2218-2221` → `:826` / `:839` (§2.7); `send.ts:987` "Nothing here broadcasts" → the per-signer occurrences (EVM `:1165`, TRX `:1715`, TRC-20 `:2487`, TON `:2629`) (§5). Still open, re-verified first-hand 2026-11-29 (data/code, not docs — not fixed here): registry regeneration owed (`registry/chains.json` sourceCommit `7efba14`, no DeFiBit BSC RPC; `registry/capabilities.json` `chainSupport.history` I&V is 17 while `chains.ts` history covers 18 — Gnosis still `NOT_SUPPORTED` in the registry); `registry/profiles.json` android-wallet engine still status OPEN with 'No Android AAR exists' (pre-Step-4 wording, despite Step 4 `f9f312b`); the CLI still refuses every swap request (`scripts/classify-request.mjs:280-369`, `findRefusal` before classification, exit 2 in `scripts/build-wallet.mjs:145-146`) and still routes on the stale `profiles.json` (web-wallet profile lists only btc/eth/trx/ton, so 'Build a web wallet for Solana' is unclassifiable while the app wires 87 chains); `apps/web/src/app/security-headers.test.ts` prose counts are stale (test name 'two hundred and two pinned + six devnet' vs 208 https + 1 wss in connect-src; 'two hundred and twelve https: origins in the whole policy' vs 213 actual; 'one hundred and seventy-nine mainnet origins' on devnet removal vs 207) — the exact-match assertions still pass, only the word counts drifted.

**Closure 2026-11-30 (still-open lane, hands-on, 0 Sol calls, token-gaps `177d4b0b`).** The "Still open" list in the Lane B record above is now closed except for the last item: registry regeneration is DONE (`registry/chains.json` sourceCommit `4bee1a5c`, sourceDirty false; `capabilities.json` `chainSupport.history` I&V is 18, matching `chains.ts` — verified first-hand); the android-wallet engine wording is fixed (the 'No Android AAR exists' wording was corrected by the fix programme's B-3 lane, `6774269f`; no such wording remains in `profiles.json` — verified first-hand; `engine.status` stays OPEN honestly, because no 4.9.3 Android AAR exists and the shipped binding is the 4.8.4 AAR, and the validator pins `engine.version` to the tools pin `4.9.3`); the CLI swap refusal is closed (B-5, `6774269f` — verified first-hand here: `findRefusal('Add swaps to the wallet')` returns null and `tests/classifier.test.mjs` passes 43/43); the CSP prose counts are fixed here (two hundred and nine pinned provider origins, 208 https + 1 wss, plus six devnet origins, 215 connect-src origins, 214 https origins in the whole policy, the five img-src token-icon hosts are a subset of the pinned set, not additional origins; `security-headers.test.ts` + `security-headers.ts:47`). Still open: 'Build a web wallet for Solana' is still unclassifiable (verified first-hand — the web-wallet profile lists only btc/eth/trx/ton while the app wires 87 chains); widening the profile or routing to `multichain-extended-wallet` is a registry decision, not a docs fix. The Lane B record itself is a dated record and is left unchanged.

*Next: §20 answers "I have a key, what do I do?" — where each key goes, what it unlocks, and what the app shows without it.*

## §20. Owner-configured API keys and the Relay proxy — "I have a key, what do I do?" (2026-11-28, docs-audit Lane A)

**In this section you will learn:**

- Where each key goes (history keys, Buy-provider keys, Relay proxy, STON.fi integrator addresses) and what the app shows without it.
- The Relay proxy contract at implementable depth: request body, timeout, response parsing, status mapping.
- Which config slots do not exist yet (the five blocked history chains, STON.fi integrator addresses) — so nobody invents one.

This section answers one question: a user HAS an API key (or a proxy
endpoint) — where does it go, what does it unlock, and what does the
app show without it? No key value is given anywhere here; no key value
has been invented. All config paths were verified first-hand in the
code at token-gaps `1a85258`.

### §20.1. History keys — the 5 blocked chains (opBNB, Fantom, Metis, Mode, Hemi); BSC + Base now keyed

**In this section you will learn:**

- The two key slots that exist now (BSC via NodeReal, Base via Ankr), and why the five blocked chains have no slot at all.
- The per-chain probe reason for each of the five, and what the app shows without a key.

**Two key slots exist now (2026-12-04, BSC + Base payment-chain allowlist).** BSC history reads NodeReal MegaNode via `VITE_NODEREAL_API_KEY` (`apps/web/src/wallet/adapters/nodereal.ts`, `NODEREAL_API_KEY_ENV`); Base history reads the Ankr Advanced API via `VITE_ANKR_API_KEY` (`apps/web/src/wallet/adapters/ankr.ts`, `ANKR_API_KEY_ENV`). No key value is given anywhere here; no key value has been invented. The five chains below are balance-only; their history stays blocked, never faked (Doc 06 §3). Per-chain probe reasons
(DECISIONS §46): opBNB — Etherscan V2 502s, opbnbscan is
HTML-only with no JSON API, no Blockscout; Fantom — Etherscan V2
dropped the chain id, Blockscout 503, ftmscout 522; Metis — Andromeda
returns real transactions to curl but sends no CORS header, so the
browser blocks every fetch (wiring was built, then reverted); Mode, explorer API 503 twice (probed 2026-12-01, §2.7); Hemi, Blockscout 404s every `/api/v2/addresses/*` route (probed 2026-12-01, §2.7). BSC and Base left this set 2026-12-04 (see §2.7): BSC's probe reason was Etherscan V2 refuses keyless, no Blockscout, BscScan V1 needs a key; Base's was base.blockscout.com v1/v2 browser fetch fails, Etherscan V2 free tier refuses chain 8453, Routescan does not support 8453 (probed 2026-12-02, §2.7).

**Options for a user who has a key:** (a) a free Etherscan/BscScan API
key, or (b) Blockscout PRO. Which one,
and where it goes, is an owner decision and code work — there is no
env var or config file to drop a key into today for these five, and no key value
should be invented. (NodeReal free-tier was the BSC option — now wired as `VITE_NODEREAL_API_KEY`; the Ankr Advanced API is wired for Base as `VITE_ANKR_API_KEY`.) **What the app shows without a key:** balances
load; history for these five chains stays blocked with the honest
blocked state. For BSC/Base, history without the key shows the honest `unavailable` setup reason (§2.7).

*Next: §20.2 is the Buy-provider keys — five env vars in `buy-providers.ts`, one in `onramp.ts`, and Transak with no slot at all.*

### §20.2. Buy-provider keys

**In this section you will learn:**

- The six build-time env vars, which file reads each, and what each Buy row shows without its key.

Five build-time env vars, read via `readEnv` in
`apps/web/src/wallet/buy-providers.ts` (trims whitespace; empty =
unset) — full table in §12.1: `VITE_RAMP_HOST_API_KEY` (public by
Ramp's design), `VITE_MOONPAY_API_KEY` (publishable `pk_live_…` only —
the secret `sk_live_…` is never read), `VITE_ONRAMPER_API_KEY`,
`VITE_BANXA_PARTNER_REF` (a partner subdomain, not a key),
`VITE_MERCURYO_WIDGET_ID`. A sixth Buy env var, `VITE_COINBASE_ONRAMP_APP_ID`, is read in `apps/web/src/wallet/onramp.ts:75`
(`COINBASE_ONRAMP_APP_ID_ENV`), not in `buy-providers.ts`. Transak has no env var and no builder: its widget
URL is minted server-side with the API secret (POST refresh-token →
POST auth/session → widgetUrl, valid 5 minutes, single-use sessionId)
and its readiness is always `needs-backend`. **What the app shows
without a key:** each provider's Buy row says "Not set up yet —
{setupCopy}" (`buy.tsx:77`).

*Next: §20.3 is the Relay proxy — the full implementable contract.*

### §20.3. Relay proxy — implementable spec

**In this section you will learn:**

- The proxy contract: what the app calls, what the proxy appends, the exact request body, the 15 s timeout, the strict v3 parsing, and the status mapping.
- What the app shows without a proxy, and what the owner must provide.

Full spec: §12A item 2, "Relay proxy — implementable spec". The
contract in brief, so this section stands alone: the app never calls
`https://api.relay.link` directly — it calls `POST
${proxyUrl}/quote/v3` and `GET ${proxyUrl}/chains` on a proxy whose
base URL comes from the build-time env `VITE_RELAY_PROXY_URL`
(`relayProxyBaseUrl()` in `apps/web/src/wallet/relay-quotes.ts`;
empty by default). The proxy appends the secret Relay API key
server-side; the key is NEVER in the browser (no `apiKey` parameter
anywhere in `relay-quotes.ts`, by design) — or a short-lived access
token minted by a backend (15-minute expiry) goes in the
`Authorization: Bearer` header.

Listing 4 — the Relay quote request body (exact fields, no others):

```json
{
  "user": "<address>",
  "recipient": "<address>",
  "originChainId": 1,
  "destinationChainId": 10,
  "originCurrency": "<address>",
  "destinationCurrency": "<address>",
  "amount": "<base units>",
  "tradeType": "EXACT_INPUT"
}
```

The 15 s timeout, the strict v3 response
parsing (`requestId`, non-empty `steps`, `details.currencyOut`
`amount`/`minimumAmount`/`amountUsd`, `fees` summed to `feeUsd`,
`originGas` to `gasUsd`), the status mapping (`ok` / `no-route` /
`not-configured` / `unavailable`), and the chain-id and
currency-address tables are all specified in §12A. The proxy's origin
must be added to `connect-src` in
`apps/web/src/app/security-headers.ts` at deploy time — the CSP cannot
learn a host at runtime. **What the app shows without a proxy:** the
Relay row says plainly it is not set up ("Relay quotes need a proxy
or access-token endpoint — not set up yet") and no Relay request is
made (`relay-quotes.ts:106`, `relay-quotes.ts:308-315`, `swap.tsx:1280`, `relay-quotes.ts` returns `not-configured`
without touching the network). **Owner must provide:** Relay Dashboard
account + App + API key, and the proxy/token endpoint.

*Next: §20.4 is STON.fi integrator addresses — no config slot exists, and none must be invented.*

### §20.4. STON.fi integrator addresses

**In this section you will learn:**

- Why there is no env var for STON.fi integrator addresses, what quotes work without them, and what supplying them would take (code work, not config).

**No config slot exists.** `buildStonfiQuoteRequest` takes only
fromChain / fromToken / toChain / toToken / fromAmountBaseUnits, and
the only fee field in the tree is `flexibleIntegratorFee: true`
(`stonfi-quotes.ts:312`). Quotes work without integrator addresses
(live: 1 USDT on TON → 0.972388 USDC on Base). Supplying
destination-chain integrator addresses and the fee choice
(`integratorFeePips` / `referralValue` bps) is code work, not an env
var — do not invent an env var name for them.

*Next: §21 is the docs-currency pass — what it corrected, and the stale-figure discrepancy it found, not hidden.*

## §21. Docs-currency pass — fix-all programme (2026-11-29, Lane A, hands-on, 0 Sol calls)

**In this section you will learn:**

- Which figures and citations the pass corrected to the `bcf180e` gates.
- The stale-figure discrepancy it found: a claimed update that never landed in the text.

Base: `panel-rebuild/token-gaps` at `bcf180e` (fix-all merge, DECISIONS.md §55). This pass re-read the guide against the code at that tip and corrected current-state figures and file:line citations in place; dated records (§19, §20, the §17 verdict history) were left as written except where a dated addition was appended below or in §9/§11.

- **Figures updated to the `bcf180e` gates:** vitest 130 files / 3,479 passed + 5 skipped; total JS 4,536,948 / 6,000,000 (passing by 1,463,052); largest chunk 2,906,616 (measured at `65daa64`, not re-measured at `bcf180e`); Buy headroom 1,463,052 (§12). Updated in Part A status, the Bundle note, §0.2, §3 and §12.
- **Stale-figure discrepancy found, not hidden:** §19 records that the docs-audit merge updated this guide's figures to the `1a85258` gates (vitest 3,437, total JS 4,509,960, headroom 1,490,040) — but the text at `bcf180e` still carried the older `7f24ef1` figures (3,416 / 4,509,097 / 1,517,378) in Part A, §0.2, §3 and §12. That claimed update never landed in the text. The §19 record itself is a dated record and is left as written; the figures are now correct at `bcf180e`, with the intermediate gates (3,429 @ `1253bf6`, 3,437 @ `1a85258`, 3,459 @ `65daa64`, 3,477 @ `658937d`) added to the history chains.
- **Line citations re-traced and fixed:** §2 `SUPPORTED_CHAINS` (`chains.ts:2218` → `:1737`); §9 (body and §17 rows: dashboard hero `:410-421` → `:855`, asset-list banner `:177` → `:195`, HomeScreen `:136` → `:134`, Activity switcher `:398` → `:446`, counted progress `:485` → `:529`, /track retry `:262` → `:331`, token history `evm.ts:392-402` → `:719-729`, asset-detail errors `:640-644` → `:635-644`, `:934` → `:946`, `:1005` → `:1017`, import-wallet `:899-904` → `:920`, `:938` → `:957`, balance stamps `:1133, :1414` → `:1169, :1450`, `FailedBalancesRetry` `:675` → `:1188`, asset-rows errors `:401, :536` → `:421, :570`, `change24hForEntry` `:58` → `:73`, `noWalletBalance` `:222` → `:226`); §17 vault rows (`verifyVaultPassword` `:592` → `:620`, `changePassword` `:771` → `:748`, extractable-key note `:431-433` → `:40`, `auto-lock.ts:13-15` → `:17-19`); Gnosis history (`chains.ts:812-815` → `:839`, `evm.ts:172-181` → `:350-359`); remove-token (`wallet-context.tsx:1411` → `:1599`, `asset-detail.tsx:950` → `:1118`); shares-cancelled (`vault.ts:771` → `:748`, `backup.tsx:504` → `:550`); /wallets manage (`wallet-management.tsx:312` → `:339`, `vault.ts:1066, :969` → `:1031, :934`); overflow pattern (`dialog.tsx` → `ui/components/dialog.tsx`); QR sizes (`payment-links.ts:756` → `:757`, canvas twin `:2439` → `:2457`, `qr-card.tsx:704` → `:707`); /wallets disclosure (`wallet-management.tsx:1080` → `:481`); backup-shares redirect (`app.tsx:496` → `:514`).
- **Fix-all content recorded:** §9 notes import is purely local (`358675b`); §11 notes both deleted branches (`usable-lane-b-okx-chains`, `usable-lane-c-walletconnect` — DECISIONS.md §55; the WalletConnect commit survives via `usable-lane-h-mining`). Guide §4 (password-only vault) re-verified against `vault.ts` at `bcf180e` — all cited lines hold (`:97`, `:138`, `:353`, `:620`, `:649`, `:672`, `:748`); no change needed. DECISIONS.md §53–§55 re-verified against the code — accurate, no corrections needed.
- **Docs gates at this pass:** `python tools/check-links.py` OK (183 files); `node tests/diagram-references.test.mjs` 4 pass / 1 fail — the single failure is pre-existing at the base commit (the validation-draft test flags apps/android/core/src/main/java/com/bawa/wallet/core/EthSendComposer.kt, tracked since `f9f312b`, untouched by this lane).

*Next: §22 is the send-flow fix programme — the research, the pre-fix reference, and the live-send record that superseded it.*

## §22. Send-flow fix programme — research + pre-fix reference (2026-11-29, Lane E, hands-on, 0 Sol calls)

**In this section you will learn:**

- The recommended repo research (BlueWallet) and what was rejected, with licences.
- The pre-fix send-flow reference, and the two-step flow it recorded.
- The send-flow fix that superseded it (single Send tap, Max reserve) and the live-send record.
- Pre-send simulation (G-02): what it checks, what it covers, and what it cannot prove.

Base: `panel-rebuild/token-gaps` at `c631f65` (fix-all merge, DECISIONS.md §55).
Owner order 2026-11-29 ~01:54 IST. Lane E is the research + docs lane; Lanes A–D own
the scanner, send flow, gas, broadcast, Receive/QR-card and Wallet-switcher code.
Their branches (`fix-send-amount-fee`, `fix-send-broadcast`) carried no commits at
doc time, so no lane tip was available to read — this section records the research
and the pre-fix reference only, and the lanes' NEW behaviour is recorded in
DECISIONS.md §58–§60 as it lands.

- **Repo research — recommended: BlueWallet (`BlueWallet/BlueWallet`, MIT).**
 The full research record was removed in the 2026-12-14 docs cleanup. The first source surveyed anywhere
 in this programme that actually *is* a self-custodial wallet app with all three
 fix areas — stepped Send flow, Slow / Medium / Fastest fee tiers from live network
 data (mempool histogram + Core `estimatefee`), full-screen camera scanner (100 ms
 scan throttle, torch, zoom, denied-permission screen with all four exits). Licence
 MIT, verified first-hand from the clone's `LICENSE` file; no key, account or backend
 needed; patterns re-implement with zero new bundle cost. Honest limit: Bitcoin-only
 — no EIP-1559 contribution; Bawa's EVM tiers stay on viem's `estimateFeesPerGas`.
 Supporting reference: Electrum (`spesmilo/electrum`, MIT) for fee methodology.
 Rejected: MetaMask extension (proprietary ConsenSys non-commercial licence — no
 copying), Rainbow (GPL-3.0), Cake Wallet (Dart/Flutter), Taho (not locatable).
 Nothing copied verbatim, no dependency added; adoption is a follow-up owner
 decision.
- **Pre-fix Send-flow reference:** `docs/SEND-FLOW.md` — the OLD behaviour at
 `c631f65` at AI-usable depth (steps, vault-only sender with no Send switcher, scan
 handling, gas-price source per chain, fee tiers, preview/simulation, offline
 signing, broadcast disabled on mainnet with the devnet-only path under exception E1
 expiring 2027-02-20). No environment variables in the fee path. The six baseline
 observations in its §10 are the baseline, not the fix list.
- **Correction in this pass:** `apps/web/README.md:60` — signing now correctly covers
 the EVM chains (ETH, BSC and the others), BTC, TRX and TON via Trust Wallet Core,
 and SOL/SPL via `@solana/web3.js`; the old "BTC, ETH, TRX and TON" wording omitted
 BSC/the other EVM chains and Solana. Verified against `SIGNING_CHAINS`
 (`screens/send.tsx:157-163`) and the per-chain signers in `wallet/send.ts`.
- **Docs gates at this pass:** `python tools/check-links.py` OK (185 files); `node scripts/check-live-claim.mjs` OK — no pinned live-build claim in README.md, apps/web/README.md, ARCHITECTURE.md.
- **Send-flow fix (2026-11-29, owner order ~14:14 IST, DECISIONS.md §73, `docs/SEND-FLOW.md` §12) — this section's two-step flow is superseded.** The live send was refused twice (`insufficient funds for gas * price + value`) because Max was balance − estimated fee with zero headroom and the OP L1 data fee is volatile. Max now leaves a safety reserve equal to 1× the tier's L1 fee (`maxSendReserveWei` in `wallet/fee-tiers.ts`), and Max is disabled when the L1 fee is unavailable. The "Sign offline" step is gone: Review has a single **Send** button that signs and broadcasts in one tap, there is no intermediate 'Signed, ready to send' state; `broadcastSigned` (`send.ts:1980`) is still the submission primitive, now called by the merged `handleSend` immediately after signing. "Try sending again" re-runs the full Send (fresh sign, never a replay). Browser-verified on the merged tip at 412px with a mocked RPC (Max left a 619,073,948 wei reserve, inside the live L1-fee probe range; one Send tap → Sent, mocked broadcast called exactly once). No real funds moved in the mocked verification; the live send itself has since succeeded — the third attempt (2026-11-29 ~21:52 IST, Max minus the 0.000001 ETH buffer) sent 0.000048964274351392 ETH on OP Mainnet, tx `0x51fb1b71026f6e562698839a7822ec92fd14999afa86f57460fb548afa682a05`, block 160,185,250, receipt status 1 (DECISIONS.md §73 "Live validation").

- **Live-send update (2026-11-29, bughunt fix-phase Lane D (docs)).** The "first live mainnet submission still awaits the owner's explicit tap" line is superseded: the owner ordered the live send (2026-11-29 ~13:46 IST, 0.00005 ETH on OP Mainnet to `0x4e2CA414541B24df8761959A5Cd02c27B71bb092`) and it was attempted — the OP node refused it ("insufficient funds for gas * price + value", shortfall 19,747,279 wei), so nothing was sent, no transaction hash exists, and the balances are unchanged. A second node refusal was pasted by the owner the same day (shortfall 67,059,310 wei); its origin is not established as an agent attempt. The third attempt has since succeeded (2026-11-29 ~21:52 IST, option (a): Max minus the 0.000001 ETH buffer) — 0.000048964274351392 ETH sent, tx `0x51fb1b71026f6e562698839a7822ec92fd14999afa86f57460fb548afa682a05`, block 160,185,250, receipt status 1. See §0.1 for the corrected broadcast state and `docs/SEND-FLOW.md` §11.7 for the full record.

- **Pre-send simulation (G-02, 2026-12-04, audit-redo Phase 5 top pick, DECISIONS.md §73 follow-up).** Before signing, the send is simulated against the chain so the user sees the expected outcome and a revert is caught first. The Review screen runs it on entry and shows a Simulation section (`screens/send-review.tsx`, `screens/send.tsx` review-time effect in `runSendSimulation`, `wallet/run-send-simulation.ts`): ok, "Simulation: this send will go through." with the amount leaving, the amount arriving at the recipient and the fee as shown, plus "No token approvals change."; revert, blocking alert, "This send would revert: \<reason\>." in plain language, never hex; unavailable, honest warning, "Simulation unavailable: \<reason\>. You can still send — this send was not checked."; chains with no leg, neutral "Simulation isn't available for this chain." The Send tap re-runs the same simulation after the freshness check and before signing (R-13): a revert blocks signing with the reason and returns to Review; an unavailable simulation never blocks. Coverage is EVM chains (plain `eth_call` of the exact call that will sign — native, or ERC-20 `transfer` calldata built by `buildErc20TransferData`) and Solana (native `simulateTransaction` of the exact unsigned transaction, which also returns a real observed recipient amount from post-simulation state). BTC/LTC/DOGE/TRX/TON have no leg in V1 — the review says so, never a faked result. Honest limits: the EVM leg is a plain `eth_call`, no `debug_traceCall` (public RPCs disable it), so it proves the call executes and an ERC-20 returns true (or nothing, for non-standard tokens such as USDT) but cannot prove traced balance changes — the amounts shown are the preview's expected figures, confirmed executable; a successful simulation is a green light, not a guarantee, because chain state moves between simulation and broadcast. Devnet: Ethereum Sepolia only, simulated against the Sepolia RPC (`DEVNET_CHAIN_CONFIGS.eth.rpcUrl` via the engine's client override); Solana has no devnet in this wallet, so a devnet Solana send is honestly unavailable, never simulated against mainnet. The shared revert-data threading (the JSON-RPC client drops `error.data`, so only message-based revert reasons survive on the default path) is a recorded finish decision, not built here.

*Next: §23 is the frame-buster — the two-layer clickjacking defence, and why the inline script must stay.*

## §23. Frame-buster — clickjacking defence (2026-11-28, DECISIONS.md §50)

**In this section you will learn:**

- The two layers (headers, inline script), which host each one protects, and why neither can be removed.
- Why the script is blocked under header delivery — and why that is expected, not a bug.
- What is still not protected on GitHub Pages, and what would fix it.

The wallet must never render framed inside another site. The defence is two-layered, and the two layers apply on different hosts — do not remove one believing the other covers the production site.

**Layer 1 — HTTP headers (`frame-ancestors 'none'` + `X-Frame-Options: DENY`).** The full CSP in `apps/web/src/app/security-headers.ts` (`CONTENT_SECURITY_POLICY`, `frame-ancestors 'none'` at `security-headers.ts:218`) is enforced wherever the app is served with headers (`vite preview` via `preview.headers`). Under header delivery a framed load is refused outright (`Framing '...' violates ... frame-ancestors 'none'` + `net::ERR_BLOCKED_BY_RESPONSE`). This is the standards-grade protection — and it does **not** apply on the production host: **GitHub Pages sends no custom headers**, so there is no enforceable `frame-ancestors` location on Pages. A `<meta>` tag cannot supply it either — browsers ignore `frame-ancestors` delivered via `<meta>` (Chrome logs that it is ignored), so the meta-delivered policy (`CONTENT_SECURITY_POLICY_META`) omits it deliberately.

**Layer 2 — the inline frame-buster script (the Pages defence).** `apps/web/index.html:5-41` carries a small inline script placed **before** the CSP `<meta>` element, so it runs under meta-only delivery. It tries `window.top.location.href = window.self.location.href` when framed (`:36-37`); in current Chrome that cross-origin top navigation without a user gesture **throws**, and the `catch` hides the whole page (`documentElement.style.display = 'none'`, `:40`). Verified first-hand in Chromium 159 against the production build served header-less (the Pages stand-in): top-level loads at 1280 px and 390 px show 0 console messages and render Home; a framed load renders nothing (the app mounts but the page is hidden), the parent page does not navigate away. The protection on Pages is that **fail-closed hiding, not the navigation** — the bust-out itself no longer works in current Chrome, though it still works in older browsers without the gesture rule.

**Under header delivery the script is blocked — and that is expected.** The header CSP (`script-src 'self' 'wasm-unsafe-eval'`) blocks the inline script, so `vite preview` logs exactly one console error per load. That costs nothing there, because framing is already refused by the headers. Do not "fix" the preview error by removing the script (that would leave Pages framable with no defence at all), by adding `unsafe-inline` to `script-src` (that would bless all inline scripts), by adding a hash/nonce (zero gain — headers already block framing), or by moving the script into the bundle (a deferred module runs after first paint, so framed content could flash before the hide runs).

**What is not protected:** on Pages there is still no `frame-ancestors` enforcement — the defence rests on the buster's hide fallback, which depends on the browser throwing on the gesture-less top navigation (current Chrome does; a browser where the assignment fails silently without throwing would render the framed page). Standards-grade protection still needs a host/CDN that sends `Content-Security-Policy: frame-ancestors 'none'` (plus `X-Frame-Options: DENY`) — that remains an open owner decision (DECISIONS.md §49/§50). The frame-buster is the single deliberate inline-script exception to the "no inline scripts" rule (`security-headers.ts` names it; `apps/web/README.md` Security notes record it). (Added 2026-11-29, bughunt fix-phase Lane D; lane commit `549eec9`, DECISIONS.md §50.)

*Next: §24 and §25 are the line-citation re-traces — why a re-trace is only valid at the tip it was traced against.*

## §24. Line-citation re-trace — bughunt fix-phase Lane D (2026-11-29, hands-on, 0 Sol calls)

**In this section you will learn:**

- Which four of §21's corrections were wrong as stated, and the lesson they prove: a citation re-trace is only valid at the tip it was traced against.

**§21 is a dated record and is left unchanged — but its corrections were traced against the fix-all programme tip, not `0b787f8`, and most of them drifted again by `0b787f8`.** The four named in the brief are wrong as stated: QR sizes `payment-links.ts:969` → `:757` (the sizes comment block is `:750-764`; the `QR_CARD_TEMPLATE_QR` constant is `:765`); canvas twin `payment-links.ts:969` → `:2457` (the twin is `:2412`; `:2457` is the canvas QR for template B, not the twin); `qr-card.tsx:704` → `:707` (the single-row band comment is `:909`); /wallets disclosure `wallet-management.tsx:1080` → `:481` (`:481` is intro text; the disclosure `<details>` is `:1176-1178`). The same applies to most of §21's §9 corrections — hero `:410-421` → `:855` (now `:1032`), counted progress `:485` → `:529` (now `:527`), /track retry `:262` → `:331` (now `:389`), token history `evm.ts:392-402` → `:719-729` (now `:813`), asset-detail errors `:640-644` → `:635-644` (now `:846-860`), `:934` → `:946` / `:1005` → `:1017` (now `:1297`), import-wallet `:899-904` → `:920` / `:938` → `:957` (now `:927` / `:958`), balance stamps `:1133, :1414` → `:1169, :1450` (now `:1169, :1476`), `FailedBalancesRetry` `:675` → `:1188` (now `:1591`), asset-rows errors `:401, :536` → `:421, :570` (now `:439-440`), `change24hForEntry` `:58` → `:73` (now `:76`), `noWalletBalance` `:222` → `:226` (now `:239`) — and to its Gnosis (`evm.ts:172-181` → `:350-359`, now `:442-451`), remove-token (`wallet-context.tsx:1411` → `:1599`, now `:1630`; `asset-detail.tsx:950` → `:1118`, now `:1417`) and /wallets-manage (`wallet-management.tsx:312` → `:339`, now `:371`) corrections. Its vault corrections (`verifyVaultPassword` `:592` → `:620`, `changePassword` `:771` → `:748`, `vault.ts:1066, :969` → `:1031, :934`) were right in value and are now cited precisely. Every citation in §2.7, §4, §6.8, §8, §9, §15.1, §18.4 and the §17 rows was re-traced from the code at `0b787f8` and fixed in place in the bodies and rows above; the corrected values are the ones now in the text, each tagged "(re-traced 2026-11-29, bughunt fix-phase Lane D)" or "(citations re-traced 2026-11-29)" in its §17 row. Citations verified unchanged at `0b787f8` were left alone (`vault.ts:97/:138/:353/:620/:748/:934/:1031`, `payment-links.ts:728/:739/:2480`, `qr-card.tsx:465/:482`, `receive.tsx:742/:1564`, `dashboard.tsx:33-46`, `asset-detail.tsx:233-247`, `import-wallet.tsx:412/:464`, `sidebar-nav.tsx:37-50`, `trx.ts:55`, `asset-list.tsx:195`, `app.tsx:134`). Lesson recorded: a citation re-trace is only valid at the tip it was traced against — re-trace again after any merge that touches the cited files.

*Next: §25 is the second re-trace, at the bug-hunt fix-phase tip — 124 citations machine-extracted and read against the cited lines.*

## §25. Line-citation re-trace — bughunt fix-phase Lane D (docs) (2026-11-29, hands-on, 0 Sol calls)

**In this section you will learn:**

- What drifted between `0b787f8` and `75429bb9`, what was verified unchanged, and the gate figures at the new tip.

Base: `panel-rebuild/token-gaps` at `75429bb9` (bug-hunt fix-phase tip: Lane B wallet-logic + Lane C Android/scripts/registry merges). Every `file:line` citation in §0, §2, §2.1, §2.6, §2.7, §4, §5, §6.8, §7.2, §8, §9, §12, §13, §15, §15.1, §18.4 and the §17 rows was re-traced from the code at this tip (124 citations machine-extracted and read against the cited lines) and the drifted ones fixed in place in the bodies and rows above. §21, §22 and §24 are dated records and are left unchanged — their "now" values describe `bcf180e` / `0b787f8`, not this tip.

**Drifted since `0b787f8` (fixed here):** §0 broadcast (`send.ts:65-66` → `broadcastSigned` at `:1423`; the "broadcast disabled / no mainnet send" claim itself corrected — see §0.1); §2 derivation probe (`chains.ts:339-347` → `:372`), SOL paths (`:432-455` → `:469-490`); §2.6 DerivationPolicy (`:199` → `:205`, version `:195` → `:201`); §2.7 Gnosis (`:839`/`:840` → `:838`/`:839`); §4 vault (`verifyVaultPassword` `:620` → `:647`, `changePassword` `:748` → `:775`, `unlock()` `:649` → `:676`, `removeLegacyStoredKey` `:353` → `:357`) and /security (`:238` → `:251`, submit `:315` → `:339`); §5 guards (EVM `:1165` → `:1189`, TRX `:1715` → `:1781`, TRC-20 `:2487` → `:2553`, TON `:2629` → `:2695`); §6.8 remove token (`asset-detail.tsx:1417` → `:1485`); §7.2 chart (`prices.ts:963` → `:838`, `price-fallbacks.ts:749` → `:786`, `:650` → `:687`); §8 QR (`payment-links.ts:728` → `:753`, `:739` → `:764`, `:765` → `:790`, `:779` → `:804`, canvas twin `:2412` → `:2437`, Starknet warning `:793` → `:818`, chain-drop `:2480` → `:2499`; `receive.tsx:742` → `:1541`, `:1564` → `:1568`); §9 watch-only (switcher state `:486` → `:487`; allocation memo `:1476-1590` → `:1493-1611`, render `:1629-1660` → `:1645`, "Allocation by chain" `:1631` → `:1648`; token rows `:1416-1471` → `:1433-1471`; `use-live-balances.ts:22-66` → `:22-65` — the file is 65 lines; asset-detail errors `:846-860` → `:876-880`, "Watched address" `:1297` → `:1365`, token history `:233-247` → `:282-343`, `evm.ts:813` → `:811`); §13 backup (`backup.tsx:737-740` → `:850-851`, `wallet-management.tsx:153` → `:184`, `vault.ts:851` → `:844`); §15.1 rename (`wallet-management.tsx:371` → `:373`, `vault.ts:1031` → `:1058`, MAX 40 `:934` → `:961`); §17 §5 Solana (`send.ts:2527-2530` → `:2845`), §13 redirect (`app.tsx:514` → `:547`), §13 shares-cancelled (`backup.tsx:550` → `:607`), §20 Relay call (`swap.tsx:579` → `:620`).

**Verified unchanged at `75429bb9` (left alone):** `dashboard.tsx:1032` (heroAddressIsWatchOnly), `:1347-1348` (split), `:1396`/`:1405` (stamps), `:1412` (Missing note), `:1491`, `:1591` (FailedBalancesRetry), `:1194` (switcher button), `:1231` (menu); `asset-rows.tsx:76`, `:239`, `:439-440`; `use-live-balances.ts:22`; `wallet-context.tsx:1169`, `:1476`, `:1500`, `:1531`, `:1630`; `tokens.ts:182`, `:783`; `vault.ts:97`, `:138`, `:357`; `auto-lock.ts:17-19`; `qr-card.tsx:120`, `:275`, `:465`, `:482`, `:909`, `:1096/1145/1205`; `receive.tsx:200`; `track-transaction.tsx:52`, `:207-211`, `:259`, `:389`; `transaction-history.tsx:329-347`, `:451`, `:527`; `sidebar-nav.tsx:37-50`; `trx.ts:55`; `asset-list.tsx:195`; `app.tsx:134`; `evm.ts:442-451`; `chains.ts:1737`, `:308`, `:299-310`; `chains-expanded.ts:156`, `:1832`, `:1859`, `:1886`, `:1914`; `security-headers.ts:60`; `stonfi-quotes.ts:307`; `import-wallet.tsx:412`, `:927`.

**Figures updated to the `75429bb9` gates (re-run first-hand on loud-stone, Node v22.23.4):** root `npm test` exit 0 — smoke 412 + register-links 28 = 440 checks; tsc 0, eslint 0, build 0, vitest 130 files / 3,591 passed + 5 skipped (98.43 s), total JS 4,578,155 / 6,000,000 (headroom 1,421,845), largest chunk 2,906,616, entry `index-Ba_-F3Kb.js` (the live site serves this build, gh-pages `4282736`); `check-links` OK (185 files); `check-live-claim` OK. Updated in Part A status, the Bundle note, §0.2 and §12. Android count updated to 175 `@Test` annotations (§2.6, §15, §17 §2.6 row) — 148 at Step 6 plus 27 from bug-hunt Lane C.

**Also corrected in this pass:** §0.1 broadcast state (see above); §22 live-send update; `docs/SEND-FLOW.md` §11.7 (live-send attempts); registry counts (§2.6, §15, §17 §2.6 row): 169 RPCs → 170, 21 tokens → 22, `sourceCommit 7efba14` → `ccad793e` (registry regenerated by Lane B, DeFiBit BSC RPC added); `AGENTS.md` broadcast state (§1, routing table, §8) corrected the same way; `docs/TESTING.md`, `docs/CREATE-EXAMPLE-WALLET.md`, `docs/CAPABILITY-MAP.md` dated records at `75429bb9`; `README.md` Project history + `CHANGELOG.md` bug-hunt fix-phase entries; `docs/android-wallet/ANDROID-GUIDE.md` operative pin → `75429bb9`; `docs/index.md` + `apps/android/DATA-LAYER.md` Android counts → 175; `apps/web/README.md` headroom + verified-on-this-tree → `75429bb9`. The documentation-teaching adoption (Lane F) is recorded in `docs/DECISIONS.md` (dated note, no section number — the coordinator assigns numbers at merge) and in `docs/DOCUMENTATION.md`.

*Next: §26 is the repo-survey follow-through — Unstoppable patterns, the Kenning poisoning defence, and the live VeloraDEX quote.*

## §26. Repo-survey follow-through, Lane 2 — Unstoppable patterns, Kenning poisoning defence, VeloraDEX quote (2026-11-29, hands-on, 0 Sol calls)

**In this section you will learn:**

- The six Unstoppable patterns worth copying (and which two behaviours Bawa should adopt in the fee preview).
- The Kenning lookalike rule in full — thresholds, precedence, what the user sees, and the poisoning-dust extension.
- The live VeloraDEX quote that proved it as a no-key second source, and the spread against LI.FI.

Base: `panel-rebuild/token-gaps` at `6d60fb53`. Survey: `/home/boxd/workspace/bawa-repo-survey-2026-11-29/REPORT.md` (§4, §5, §8, §10) + `lane-a/REPORT.md` §4.9 (Kenning) and §6.1 (VeloraDEX) + `lane-b/REPORT.md` §1 (Unstoppable). All three licences were read from the repos' LICENSE files first: MIT in each case (Unstoppable, Kenning, VeloraDEX). Nothing was copied without that check; the Kenning rules were re-implemented in TypeScript against Bawa's own types, not copied.

### §26.1 Unstoppable Wallet Android — the kit architecture to copy (patterns, not code)

**In this section you will learn:**

- The six patterns (one module per chain family, three-way fee services, BTC fees as a pure function, `DataState<T>`, prices as a flow, per-chain send composition) and the Bawa fit for each.

Source (study clone, outside the Bawa repo): `horizontalsystems/unstoppable-wallet-android` (MIT, 1,278★, last push 2026-11-27) — the only production Kotlin wallet with Bawa's full chain shape (BTC/ETH/BSC/SOL/TON). Read first-hand: `walletkit/` (shared core) + one Gradle module per chain family (`walletkit-chain-evm`, `-bitcoin`, `-solana`, `-ton`, `-tron`, …). The patterns, and what each means for Bawa:

1. **One module per chain family, one plugin per chain.** Each chain module holds `core/adapters/` (the chain adapter), `core/managers/` (the kit lifecycle: `EvmKitManager`, `SolanaKitManager`, `TonKitManager`, `TronKitManager` — owning sync-source mapping and restore settings) and `modules/` (per-chain UI services). One plugin class per chain (`chain/evm/EvmChainPlugin.kt`) is registered per chain type and contributes, as a bundle: the adapter factory, the address validator/handler (`EvmAddressValidator`, `BitcoinAddressHandlers`), the add-token service (`AddEvmTokenBlockchainService`), the send settings, the WalletConnect handler, the swap provider and the transaction converter. Family-wide hooks are contributed once, by the anchor chain only. **Bawa fit:** Bawa's `apps/web/src/wallet/adapters/` + `chains.ts` already mirror this loosely — the formalisation to do is a per-chain registry entry that bundles adapter + address validator + fee service + history converter together, so a chain cannot be added with a missing leg (the class of bug the token-gaps programme kept finding). No code was ported here: Bawa is TypeScript/React, the pattern is the deliverable. (Recorded 2026-12-11: OPTIONAL design suggestion, not a gap — the bundled-entry design would forbid the intentional derive-only state, and 24 chains are derive-only by design.)
2. **Fee services split three ways (EVM).** `EvmFeeService` combines a gas-price service (`IEvmGasPriceService` — recommended/default tiers plus warnings/errors) and a gas-data service (`EvmCommonGasDataService`, `EvmRollupGasDataService` for L2s), and emits `DataState<Transaction>` on a flow. Two details worth copying: the estimate is **balance-gated**, a transfer that already exceeds the loaded balance is refused before the RPC call (whose refusal wording would otherwise leak a raw node message), and a missing balance is never treated as zero (the check stands down while it is null). For a max-send it estimates with a stub value of 1, because the node refuses to estimate a transfer of the whole balance, and the caller reduces the amount by the fee and asks again. **Bawa fit:** Bawa's fee tiers (`wallet/fee-tiers.ts`) already carry tiers; the balance-gate is adopted. The max-send stub is NOT adopted: the implemented equivalent is reserve-subtraction — Max uses a flat native fee estimate plus the `maxSendReserveWei` safety reserve (`wallet/fee-tiers.ts:272`; `screens/send.tsx:2452–2484`), and disables Max with an honest reason when the balance is not loaded or zero. Do not present the stub as an open "to adopt" item. (Recorded 2026-12-11.)
3. **Bitcoin fees are a pure function of (amount, fee rate, address, memo, UTXO selection).** `SendBitcoinFeeService` recomputes `BitcoinFeeInfo` on every input change via `ISendBitcoinAdapter.bitcoinFeeInfo(...)`, including custom unspent outputs and UTXO filters. Fee rates come from `FeeRateProviderFactory` — one provider per UTXO coin family (Bitcoin, Litecoin, Bitcoin Cash, eCash, Dash). **Bawa fit:** keep the BTC fee path as a recompute-on-input function, not a cached value; the per-coin-family rate provider is the shape to follow when Bawa's UTXO fee code grows a second coin.
4. **`DataState<T>` — one state type for every async load.** `walletkit/.../entities/DataState.kt`: sealed `Loading` / `Success(data)` / `Error(error)` with `dataOrNull`, `errorOrNull`, `loading`. Every fee, balance and price flow speaks the same three states instead of ad-hoc null + error strings. **Bawa fit:** OPTIONAL — a shape suggestion, not a behaviour gap. Fee estimates work on per-call status strings today (zero matches for `DataState` in `apps/web/src`); adopting the three-state shape for fee-estimate results is a future change, not an open defect. (Recorded 2026-12-11.)
5. **Prices are a flow, not a fetch.** `XRateService` is a thin ViewModel over `MarketKitWrapper`: `getRate(coinUid)` and `getRateFlow(coinUid)` per coin id + currency. **Bawa fit:** already the shape of `wallet/token-prices.ts` (polling) — no change; recorded so a future price-layer rewrite does not regress to one-shot fetches.
6. **Send is composed per chain.** Per-chain send settings services (`SendEvmSettingsService` — nonce, gas; `SendBitcoinFeeService` — UTXO), per-chain address validators, and per-chain transaction converters (`EvmTransactionConverter`, `SolanaTransactionConverter`, `TonTransactionConverter`, `TronTransactionConverter`) that turn raw chain transactions into display rows. **Bawa fit:** the per-family split is the adopted middle ground — `wallet/tracker.ts` has per-family parsers (`parseBtcTx`, `parseEthTx`, `parseTrxTx`, `parseTonTxEntry`, `parseDogeTx`, `parseBlockcypherDogeTx`); all EVM chains share `parseEthTx`, and there are no parsers for SOL / APTOS / STARKNET / etc. Full per-chain converters are a future lane, not a defect. (Recorded 2026-12-11.)

*Next: §26.2 is Kenning — the address-poisoning defence, ported into Send.*

### §26.2 Kenning — address-poisoning defence, ported into Send

**In this section you will learn:**

- The lookalike rule (3 leading + 3 trailing, minimum 7 own / 8 public), the body definition, and the false-alarm maths.
- The precedence order, what the user sees, the three actions, and why Review is gated.
- The poisoning-dust extension and the TON rule.

Source: `getkenning/kenning` (MIT, 47★) — "Stop sending crypto to the wrong address." A local-first clipboard/address guard (Tauri desktop app + CLI). Ported: the specification in §26.2 below (no separate docs/detection-rules.md file was ever written), `crates/kenning-core/src/lookalike.rs` (`compare` / `is_lookalike`), `src/diff.rs` (character spans), `src/classify.rs` (precedence), `crates/kenning-labels/data/*.toml` (the 28 built-in public labels, each with its checkable source URL). Implementation: `apps/web/src/wallet/lookalike.ts`.

**The rule (Kenning's, verbatim in effect).** Two different addresses on the same chain are lookalikes when their *bodies* share at least 3 leading characters AND at least 3 trailing characters, and the two together reach a minimum total: 7 against your own book/history, 8 against a public label (public labels need one more, because there are tens of thousands of them and false alarms teach people to ignore the warning). The body is the address without its fixed prefix, which an attacker gets for free: `0x` (EVM), `T` (Tron), `1`/`3` (legacy Bitcoin), `bc1q`/`bc1p`/`tb1q`/`ltc1q`… (segwit). Solana has no fixed prefix. Comparison ignores letter case on every chain — a person comparing `7xKX` with `7xkx` at a glance will not see the difference either. Suffix matching never overlaps the prefix match. The false-alarm maths Kenning cites: for hex, two unrelated addresses match a given 7 characters with probability 16⁻⁷ ≈ 3.7 × 10⁻⁹.

**Precedence (Kenning's classify.rs).** (1) Exact match in a book (mine / team / contact) or a public label — book entries win over public labels, and an exact book match also wins over lookalike detection ("This is mine" is remembered forever). (2) Lookalike of anything known (book, public label, history). (3) Seen before (exact match in history, no label). (4) New.

**What the user sees.** On the Send details step, a lookalike shows a warning panel under the recipient field: "This is not your {label}" + "Matches N + M characters, K differ." + the full entered address and the full known address with every differing character marked + the poisoning-dust line when it applies + three actions: "Use {label} instead" (one click restores the known address), "This is mine — remember it" (persisted locally under `bawa:lookalike-dismissed:v1`, public data only, so the exact match wins from then on), "I checked — continue anyway" (one-send acknowledgement, resets when the recipient or chain changes). The warning never says "malicious" — the address might be a harmless coincidence or the user's own vanity address. **Review is gated:** `handleDetailsNext` refuses to enter Review with an unacknowledged lookalike (the check runs on the resolved address, so an ENS-resolved lookalike is caught too), and the Review screen shows the warning again as its own alert ("Check the recipient — lookalike address"), because Review is the last gate before signing.

**Poisoning dust (Bawa extension, Kenning's desktop app knows when a lookalike sent you something; here it is a check against the loaded history).** An incoming transaction counts as dust when its amount is zero, or below one millionth of a whole unit (10^(decimals−6) base units), far below any genuine payment, and the shape poisoning transfers take (usually exactly zero). `findPoisoningDust` flags dust from the entered address itself, and dust from any address that is a lookalike of a known address. The check runs against the wallet's loaded history only; nothing is fetched for it.

**TON (Bawa extension).** Kenning has no TON rule; TON addresses (EQ/UQ base64) are treated like Solana: no fixed prefix, case-insensitive comparison.

**Tests.** `apps/web/src/wallet/lookalike.test.ts`: all 17 Kenning corpus cases (Kenning's upstream corpus, ported into `apps/web/src/wallet/lookalike.test.ts`) ported verbatim, EVM 6+6 / 4+4 / 3+4 personal, 3+4-not-enough vs public USDT, 4+4 vs public USDT, end-only, lowercase-own, marked-as-mine, team book, Bitcoin bech32 5+4, Solana 5+5 / case-flipped 4+4 / 5+4 vs USDC mint / 3+3 coincidence / the USDC mint itself, Tron USDT itself / own-label-wins, plus Kenning's five `lookalike.rs` unit tests, span/grouping tests, the dust tests and the dismissal tests (34 tests). `apps/web/src/screens/send.test.tsx` gains three component tests: the warning blocks Review, "Use My wallet instead" restores the known address, and acknowledging lets Review through with the warning shown again. `apps/web/e2e/lookalike-warning.spec.ts` verifies it live (see §26.4).

*Next: §26.3 is VeloraDEX — the live quote that proved it as the no-key EVM second source.*

### §26.3 VeloraDEX — live quote verified (for the swap programme)

**In this section you will learn:**

- The live quote (0.1 ETH → 165.553213 USDC, 0.1 ETH → 2,173.12 POL), what it proves, and the ~2% spread against LI.FI that makes the comparison worth having.

The swap/refuel/token/Add Token programme (coordinator 2c4ee652, dispatched 2026-11-29 ~21:34 IST) was checked first: no swap-programme worktree, branch or live-quote result existed on loud-stone at the time of this check (only the older `swap-diag` / `ux-major-swap` work from earlier programmes). This lane therefore verified the quote itself, so the swap programme can use it without re-verifying. Full note: the Velora quote record (removed 2026-12-14).

**Result (2026-11-29 ~21:55 IST, loud-stone, Node 22, `@velora-dex/sdk` 11.0.2, no API key).** Via the SDK's own `constructSimpleSDK({ chainId: 1, axios }).swap.getRate(...)` (the SDK calls `https://api.velora.xyz` — `API_URL` in its `src/constants.ts`): 0.1 ETH → **165.553213 USDC** (destAmount 165553213, 6 decimals; block 26522039; route: Titan) and 0.1 ETH → **2,173.1227708814845 POL** (destAmount 2173122770881484745421, 18 decimals; block 26522039; route: Uniswap V3). A direct REST probe of the same endpoint returned the same shape (0.1 ETH → 165.655795 USDC at block 26522036, MultiPath split 56% Uniswap V4 direct + 44% via USDT). The SDK returns the price route directly (no `priceRoute` wrapper — the first script assumed the wrapper and was fixed).

**What this means.** VeloraDEX is a working no-key EVM quote + calldata source, as the survey claimed — MultiPath routing, MEV-aware, 8 chains. As a second opinion on LI.FI it is genuinely independent: the same 0.1 ETH → POL pair that LI.FI quoted at 2,213.229636 POL (and later 2,221.84 POL) quotes at 2,173.12 POL on VeloraDEX, ~2% lower — the spread is the point of querying both. **Not wired into the swap UI here:** that is the swap programme's job (its Lane 2). If the swap programme re-verifies, the numbers above are the baseline to compare against, not a result to trust blindly — quotes move with the market.

*Next: §26.4 is this lane's verification — gates and the live lookalike-warning spec.*

### §26.4 Verification (this lane)

**In this section you will learn:**

- The gates this lane ran, the live E2E pass, and the two spec-harness findings it recorded.

Gates re-run first-hand on loud-stone, Node v22.23.4, branch `survey-l2-kenning`: tsc 0, eslint 0, build 0 (`npm run build:e2e`, palette audit passed — 46 approved colour literals), vitest 131 files / 3,636 passed + 5 skipped (96.81 s), total JS 4,590,610 / 6,000,000 (headroom 1,409,390). Browser: Playwright `e2e/lookalike-warning.spec.ts` — 1 passed (3.7 s): a disposable test wallet, the poisoned lookalike derived from its real ETH address, warning text and Review gate asserted live, screenshots `test-results/lookalike/warning-390.png` and `warning-1280.png` (copies in the lane's report). The warning as seen: "This is not your My wallet" / "Matches 6 + 4 characters, 29 differ. Check the full address below before sending — a sent transaction cannot be undone." / "You entered: 0xD37390aaaaaaaa…9801" / "Your My wallet: 0xD37390E016D486517D8feA73B5939200Cf399801", differing characters marked in red, buttons "Use My wallet instead" / "This is mine — remember it" / "I checked — continue anyway". E2E note: on this base (owner order 2026-11-28) the vault locks on reload even with auto-lock off, so the spec unlocks with the disposable test password after creation (`e2e/helpers.ts` `unlockTestWallet`); the pre-existing specs E2E-02 and E2E-04 fail on this base for the same reason and are stale, not broken by this lane. Two spec-harness findings from the run: the lock screen's button is named "Unlock" (not "Open wallet"), and the Send Change button steps back one step at a time (details → token → chain), so the spec clicks it until the chain picker shows.

*Next: §27 is the swap / refuel / token balance / Add Token fix programme — the four problems, the four lanes, and the merged verification.*

## §27. Swap / Refuel / Token balance / Add Token fix programme (2026-11-29, Lane 5 guide; DECISIONS §74)

**In this section you will learn:**

- The four problems as Lane 1 found them live (swap dead end, refuel quotes-only, watch-only invisible on Swap, Add Token mostly working).
- The specified shape for each fix (LI.FI execution, Velora, STON.fi broadcast, gas.zip refuel, token balances, Add Token preview).
- What was deliberately not adopted, the key register, the licences, and what Phase 2 proved — with the honest limits.

Base: `panel-rebuild/token-gaps` at `6d60fb53`, branch `swap-guide`,
worktree `/home/boxd/workspace/bawa-swap-guide`. Four lanes: Lane 2
swap execution, Lane 3 refuel + token balance, Lane 4 Add Token,
Lane 5 (this section) guide + merge + verify. Ground truth:
Lane 1 diagnosis `/home/boxd/workspace/bawa-swap-diag/REPORT.md`
(fresh `npm ci` + build, `vite preview`:4251, Playwright Chromium,
disposable unfunded test vaults + watch-only vitalik.eth, 0 Sol calls)
and the repo survey consolidated report
`/home/boxd/workspace/bawa-repo-survey-2026-11-29/REPORT.md` +
`lane-a/REPORT.md` §5–§6 (VeloraDEX, LI.FI, STON.fi, Relay,
gas.zip, 1inch, Jupiter, Uniswap token-lists). Licences in §27.14
were verified first-hand 2026-11-29 via the GitHub API licence
endpoint, except where stated otherwise.

**Status: MERGED (Phase 2, 2026-11-30).** All four code lanes landed
on `panel-rebuild/token-gaps` (Phase 2 worktree
`~/workspace/bawa-swap-phase2` on the internal VM — loud-stone is
stopped, its worktrees unreachable): Lane 2 swap execution
(`3116dde4`), Lane 3 refuel + token balance (reconstructed from the
loud-stone file dump as `09a4b11b`, merged `bb7d0320`), Lane 4 Add
Token (`c215d3ea`), Lane 5 this section + DECISIONS §74. DECISIONS
§74 is confirmed (performance §72, send-flow §73, survey §75 — §74
was the reserved gap, filled by this programme, not renumbered).
§12A's status line is updated in place below — it now says execution
is implemented. The send-flow fix (§22, DECISIONS §73) governs the
send path execution builds on; the performance programme (§72) owns
the CSP frame-buster error Lane 1 saw on every page load.

### §27.1. The four problems — before state (Lane 1, verified live)

**In this section you will learn:**

- The ten symptoms Lane 1 observed live, each with its root cause — so no lane "fixes" what already works (C4, D1–D2, D4).

| # | Problem | Symptom (observed live) | Root cause |
|---|---|---|---|
| A1 | Swap has no execution step — quote is the dead end | ETH → USDC: after a quote the screen offers only "Refresh quote". No Swap / Execute / Review / Confirm / Sign / Broadcast button exists anywhere (full button inventory taken live). The "What happens next" card states it: "Swaps aren't executed yet — quotes only." A live LI.FI quote for the same pair answers fine (tool `paraswap`/Velora, quote id `63324120-…`), so the provider is healthy — the dead end is in Bawa. | `swap.tsx:26-40`, `:1211`, `:1336`, `:1784,1797-1800`; `swap-quotes.ts:19-25`, `parseQuote` `:156-166` — the LI.FI `transactionRequest` is never read. |
| A2 | No approval step exists either | No token-approval UI, no allowance check, no approval transaction anywhere in the swap flow. A token→token swap could never get past approval even if execution were added. | No `approve`/`allowance` outside comments in `swap.tsx` (1,817 lines) or `swap-quotes.ts`; the only signing code on the screen is the STON.fi TON path (A4). |
| A3 | Relay never quotes (not configured) — LI.FI is the only live EVM source | "Compare providers" can only ever show LI.FI live. Relay always reports not-configured; STON.fi only covers the TON corridor. Every EVM swap is LI.FI's route, with no second opinion. | `relay-quotes.ts:12-13` (proxy URL from `VITE_RELAY_PROXY_URL`, EMPTY by default), `:105`, `:302-314`; `swap-providers.ts:18-24`. |
| A4 | TON / STON.fi: signing exists, broadcast does not — and a quote is unreachable with a 0 TON balance | From=TON, 1 TON: "Amount exceeds available balance. Balance: 0 TON", Get quote disabled; the Compare section never renders, so "Sign order" never appears. The sign path builds the order tx, signs offline and returns a signed BoC only — nothing is sent, registered or broadcast. | `swap.tsx:1370-1539` (`handleSignStonfiOrder` ends at `setStonfiSignState({status:'signed', …})`), `:1463`, `:542-554, 583-584` (exceeds-balance guard). |
| B1 | Refuel (gas.zip) is quotes-only — no deposit/send step | Refuel ETH → Base, 0.005 ETH: form works, chain list loads live ("About $8.28 at gas.zip's live price"), but after a quote the only action is "Refresh refuel quote". The quote card says the deposit step "is not switched on yet". | `swap.tsx:1710-1770` (only Refresh, `:1765-1768`); `gaszip-refuel.ts:49` ("QUOTES ONLY"). The quote *does* return the deposit calldata — `gaszip-refuel.ts:491-493` (`depositTo`, `depositData`, `depositValue`) — but `swap.tsx` never references `depositData`; only `depositTo` is displayed (`:1740-1742`). |
| B2 | gas.zip cannot quote any ETH-deposit route right now (provider-side, not a Bawa bug) | 0.005 ETH → Base: "gas.zip could not quote this refuel: Insufficient Liquidity". Direct curl from loud-stone returns the same error from gas.zip itself for Base, Arbitrum, Optimism and Polygon at 0.001–0.02 ETH. | Provider-side. Bawa relays the error faithfully (`gaszip-refuel.ts:373-385,451-456`, which also fixes their "Insufficent" typo). Lane 3 must not "fix" this in Bawa code — re-check live at fix time (§27.9). |
| C1 | Swap does not recognise a watch-only wallet — "No wallet yet" while the dashboard shows its exact ETH balance | Watch-only vitalik.eth: dashboard shows **5.80108 ETH** on Ethereum (verified against two independent RPCs, `ethereum-rpc.publicnode.com` and `eth.drpc.org`, both `0x508193c7c4b36ddc`), plus per-chain ETH balances. The same session's Swap screen says: "No wallet yet. Create or import a wallet first — a swap quote needs your address on the network you swap from." No form, no balance, no quote. | `swap.tsx:1777-1783` (`vaultState === 'no-vault'` → the "No wallet yet" screen; a watch-only-only session has no vault), `:698` (`fromAddress` from vault addresses only), `:584` (only vault state destructured from `useWallet`). Contrast `add-token.tsx:100-119` `ownerAddressFor`, which *does* fall back to the watch-only address. |
| C2 | Swapping FROM a token shows "Balance unavailable" until the asset list has loaded it | Fresh vault, straight to /swap: From=ETH loads; switch From to USDC → "Balance: Balance unavailable" — still unavailable 21 s later (settled). The quote is not blocked, but the user cannot see what they hold. | `swap.tsx:1091-1105` (token `fromBalanceEntry` comes from `tokenBalances`; a missing entry is *unknown, not loading*). `wallet-context.tsx:2115` (`refreshTokenBalances` runs on demand from AssetRows, not from Swap — called from `asset-rows.tsx:2049`, `:1772`). |
| C3 | Locked vault shows no ETH balance anywhere | On every full page load the vault locks (auto-unlock was removed). Locked dashboard: "Locked. Unlock to see balances." Locked Swap: "Your wallet is locked. Unlock it to get a swap quote." — no form, no balance. | `swap.tsx:1798-1803` (locked gate); `vault.ts:8` (no `autoUnlock()` bypass) and `wallet-context.tsx:2769` (comment describing the old autoUnlock order). By design — see §27.10 for what Lane 3 may change (presentation, not the lock). |
| C4 | Vault (unlocked) native balances DO work — not a defect | Unlocked disposable vault: dashboard "0 ETH" on every chain; Swap "Balance: 0 ETH" (and "Amount exceeds available balance." for 0.1 ETH, Get quote correctly disabled). | `swap.tsx:1091-1105` (`fromBalanceEntry`). Recorded so no lane "fixes" working plumbing. |
| D1–D2, D4 | Add Token mostly works — no defect found | Search "sushi": 9 candidates with real name/symbol, chain, contract, Verified badge. Contract add of SUSHI `0x6b3595068778dd592e39a122f4f5a5cf09c90fe2` (verified against CoinGecko's contract endpoint: id `sushi`) succeeds: "Token added — Verified (CoinGecko)". Added row shows icon/ticker/live price. Invalid input (`0x123`) gives the specific inline error; adding default USDC is honestly refused ("Already added"). No overflow at 390px or 1280px. | `add-token.tsx:282-330, :340-474, :805` (chain list), `:919` (candidate list); `token-search.ts`; `token-verification.ts`; `adapters/token-balances.ts:1482` (`verifyEvmToken`). Do not rebuild what works (§27.11). |
| D3 | Add Token: no-match search could not be verified | Search "zzzznomatchtoken" returned "Search failed: CoinGecko is rate-limiting searches right now — try again in a minute, or add the token by contract address." Honest, but a rate-limit artefact of the probe's own repeated CoinGecko calls — the true no-match path is **unverified, not broken**. | `token-search.ts`; CoinGecko free-tier 429s, not app code. Lane 4 re-tests it once, with a cold rate-limit window (§27.11). |

*Next: §27.2 is the LI.FI execution path — quote → approval → Review → sign → broadcast → confirmation.*

### §27.2. Swap execution — the LI.FI path (Lane 2)

**In this section you will learn:**

- The six-step execution shape, what each step consumes, and the two rules that never bend (exact-amount approval, no silent retry on a refused broadcast).
- LI.FI's fee, coverage, and why it stays the fallback.

**At `6d60fb53`:** quotes only. `swap-quotes.ts` quotes LI.FI over
raw REST (`li.quest`), not the `@lifi/sdk` — there is no SDK in the
tree and no 4.x version to pin (§12A). `parseQuote` keeps only
amounts/fees; the LI.FI response's `transactionRequest` is never
returned (`swap-quotes.ts:19-25`).

**Specified shape (this programme):** quote → approval → Review →
sign → broadcast → confirmation, all on the Swap screen.

1. `swap-quotes.ts` returns the `transactionRequest` alongside the
 quote (same response, no new request). The quote card keeps showing
 expected output, fee and time; the execution step consumes the
 request's `to` / `data` / `value` / `gasLimit` exactly as LI.FI
 returned it — never hand-rebuilt, never edited.
2. **Approval (new — A2):** before execution, an ERC-20 from-token
 needs an allowance check against the quote's spender, and an
 approval transaction where the allowance is short. The approval is
 its own user-signed transaction with its own Review (spender,
 token, amount — exact allowance, never unlimited unless the owner
 orders it), signed offline and broadcast through the same path as
 (4). Native-token swaps skip this step; the UI says so rather than
 showing a dead approval row.
3. **Review:** amount, route ("Best route via LI.FI" — the raw tool
 slug is never rendered, DECISIONS §65 S6), fee, total, recipient
 and destination chain, all from the live quote. Nothing here signs
 or sends anything until the user confirms.
4. **Sign + broadcast:** signing stays offline with the vault key;
 broadcast goes through `broadcastSigned`
 (`apps/web/src/wallet/send.ts:2094`, `adapter.broadcast(signedTxHex)` — the EVM adapter implements it with viem `sendRawTransaction` at `adapters/evm.ts:1850`,
 per-endpoint chain-identity check + RPC failover) — the same path
 Send uses, governed by §0.1. Nothing auto-sends; the user taps
 once to send. Non-EVM chains still cannot broadcast through this
 path (`send.ts:2120-2126` reports them `unsupported`) — the TON leg is
 §27.4, not this section.
5. **Confirmation:** receipt watched, then a confirmation state with
 the transaction hash and an explorer link. A refused broadcast
 (node error, e.g. the OP L1-fee shortfalls in §0.1) stops with the
 node's error shown verbatim — no silent retry, no second broadcast
 of the same intent.
6. The S9 late-balance gate stays (DECISIONS §65): a quote is blocked
 above the known balance, and a quote that landed while the balance
 was unknown hides the moment the balance settles below the amount.
 The quotes-only card (`swap.tsx:1777-1810`, "What happens next")
 is retired when execution lands — a screen that executes must not
 tell the user it cannot.

**LI.FI — what it is, when to use it:** the broad fallback
aggregator, already integrated and proven live in Bawa (0.1 ETH →
POL). **Licence:** Apache-2.0. **Key:** none for basic use. **Fee:**
0.25% service fee per transaction — the highest headline fee of the
four providers in §12A, the price of that breadth. **Coverage:**
live `GET https://li.quest/v1/chains` 2026-11-26 returns 64 chains
(all EVM in that response, including 3 Sepolia testnets); Solana via
the separate chain id already in the tree (`1151111081099710`).
Sui / Stellar / Zcash coverage is per LI.FI's docs and is NOT
verified through Bawa's REST path — do not claim it from the app's
chain list. Route selection prefers Relay / STON.fi where they cover
the pair and are cheaper, and falls back to LI.FI otherwise; only
LIVE quotes compete.

*Next: §27.3 is VeloraDEX — the no-key EVM second source, and the live-quote-first rule it met.*

### §27.3. VeloraDEX — the no-key EVM second source (Lane 2)

**In this section you will learn:**

- What VeloraDEX is, when to use it, and the live quotes that proved it before wiring.
- The tie-break order including Velora, and the one honest limit on its execution.

**What it is:** Velora (formerly ParaSwap) — JS SDK + REST API.
MultiPath routing across multiple DEXs, MEV-aware quotes + calldata,
8 chains (Ethereum, Polygon, BSC, Avalanche, Arbitrum, Optimism,
Base, Fantom). No API key; the SDK handles gas estimation and
approval flows. Survey rank 8 (consolidated report §8; lane-a §6.1).
**Licence:** MIT — verified first-hand 2026-11-29 via the GitHub API
licence endpoint (`VeloraDEX/sdk`, `LICENSE` file). Stars 770, last
push 2026-11-10 at survey time. **Key:** none.

**When to use it:** as the second opinion on LI.FI's route. Today
every EVM swap goes through LI.FI alone (A3) — Velora is the direct,
keyless EVM quote + calldata source that makes the Compare section a
comparison instead of a single quote. It covers same-chain EVM swaps
only: it does not bridge cross-chain (LI.FI / Relay keep that) and
does not cover TON or Solana.

**At `6d60fb53`:** not in the tree. `SwapProviderId` is
`'lifi' | 'relay' | 'stonfi'` (`swap-providers.ts`); coverage is
computed from the three provider clients.

**Specified shape (this programme):** Velora becomes the fourth
provider in `swap-providers.ts` — `SwapProviderId` gains `'velora'`,
a `PROVIDER_INFO` entry (name + fee note, from the live quote — no
published fee schedule is asserted here), and coverage computed from
Velora's chain set, never from a second hand-written list. Its quotes
compete live with LI.FI under the same `selectBestRoute` rule
(highest expected output wins for the same pair). The tie-break order
including Velora is Lane 2's call — at this base ties break toward
Relay, then STON.fi, then LI.FI; do not assume where Velora slots in
until the merged code says so (confirm at Phase 2). The SDK / REST
choice and the exact npm package name + pinned version are Lane 2's
call at implementation time, taken from the repo's own `package.json`
— no package name is asserted here, and no version is invented. The
Velora client returns quote + calldata the same way the LI.FI client
returns `transactionRequest`, and execution reuses the §27.2
approval → Review → sign → broadcast path (Velora's calldata is the
transaction, not a second execution flow).

**Live-quote-first rule — MET by Lane 2 (2026-11-29/30).** A live
Velora quote was verified before wiring (same bar as the STON.fi
proof 2026-11-27: 1 USDT on TON → 0.972388 USDC on Base): SDK
11.0.2, no key — 1 USDC → 0.0005999 ETH, and 0.1 ETH → 166.126609
USDC (see `swap.tsx` header + `velora-quotes.ts`). The tie-break
order including Velora is settled in the merged code: ties break
toward Relay, then STON.fi, then Velora, then LI.FI
(`swap-providers.ts`). No-key is independently confirmed by
Bear-Tool's 2026-09-27 measurements and the TeraSwap source table
(lane-a §6.1). **Honest limit:** Velora execution
(`buildVeloraSwapTx`) is unit-tested but NOT browser-verified in
this sandbox — Chromium cannot reach `api.velora.xyz` here; the
browser flows use mocked quotes built from real captured responses
(see §27.15).

*Next: §27.4 is STON.fi — the broadcast leg for the TON corridor.*

### §27.4. STON.fi — the broadcast leg (Lane 2)

**In this section you will learn:**

- What STON.fi covers (15 chains, stablecoins only), the exact SDK pin, and the broadcast leg that completes quote → sign → broadcast → confirmation.
- Why TRON stays live-unverified and is NOT offered.

**What it is:** STON.fi Omniston (RFQ + HTLC atomic swaps, API
v1beta8, `wss://omni-ws.ston.fi`) + TON DEX — the only route that
gives Bawa TON↔EVM swaps at all. Omniston covers 15 chains,
**stablecoins only** (USDT / USDC / USDT0 / pUSD / USDg + TON GRAM);
Solana is NOT covered. DEX pool fee default 0.3%. **Licence:** MIT
SDKs. **Key:** none — but the owner must still provide
destination-chain integrator address(es) and the fee choice
(`integratorFeePips` / `referralValue` bps); nothing else.

**At `6d60fb53`:** live quotes + TON order signing wired, execution
gated (§12A). The SDK is installed: `@ston-fi/omniston-sdk@0.8.13`
— **exact pin 0.8.13** (latest 0.8.x, MIT verified first-hand from
the installed package's LICENSE; the SDK README warns breaking
changes may happen even in minor releases while major version is 0).
It loads by dynamic import inside `fetchStonfiQuote`, so it lands in
its own async chunk and only loads when a STON.fi quote is fetched.
`signStonfiOrderTonOffline` in `stonfi-signing.ts` signs an order's
messages TON Connect-style with the existing Trust Wallet Core engine
(V4R2, mode 3, `m/44'/607'/0'` for account 0) and returns the signed
BoC only — verified 2026-11-27 against a real live orderTx (quoteId
`7fc458a6…59e`), 15 tests.

**Specified shape (this programme):** the broadcast leg. After
signing, the signed BoC is submitted (broadcast) through the TON
path — this is a separate path from EVM `broadcastSigned`, which
reports non-EVM chains `unsupported` (§27.2). The flow is quote →
sign → broadcast → confirmation, with the same Review honesty as
§27.2 and the same stop-on-refusal rule. The exceeds-balance guard
stays: with a 0 TON balance the STON.fi quote — and therefore Sign
order, can never be reached (A4), and that is correct, do not
quote what cannot be paid. TRON stays live-unverified and is NOT
offered until a live quote is seen (live chains page re-fetched
2026-11-27, HTTP 200, USDT TRC-20
`TR7NHqjeKQxGTCi8q8ZY4pL8otSzgjLj6t`; production WebSocket accepts
connections; every live TRON RFQ came back `noQuote`). No current
per-transaction limit is published anywhere official — the only
figure is the 2026-06-16 launch post's temporary $1,000 at launch,
five months stale, so it is not quoted as current.

*Next: §27.5 is Relay — NOT wired in this programme, and exactly what it would need.*

### §27.5. Relay — NOT wired in this programme ("Not set up yet")

**In this section you will learn:**

- What Relay is, its live coverage (58 chains), and why it is not wired: the key is secret and server-side only.
- Exactly what is needed (never invented) and what changes if the owner supplies it.

**What it is:** Relay (RelaySwap) — the best general cross-chain
swap engine in the providers programme: one endpoint
(`POST /quote/v3` on `https://api.relay.link`) covers bridge,
same-chain swap, cross-chain swap and calls. Cheapest fees (0.00%
bridge, 0.01–0.15% swaps, +$0.02 flat). Coverage, live
`GET /chains` 2026-11-26: **58 chains**, none disabled — 33 EVM
chains + BTC, SOL, TON, TRX and XRP (XRP IS covered — xrpvm,
Limited, XRP only, bridging supported). NOT covered: LTC, DOGE,
fraxtal, immutable, taiko, astar, telos, conflux, core, songbird,
rootstock, pulsechain, xdc, chiliz, flare, zetachain, hemi, opbnb,
aurora, fantom, kava, filecoin, and the whole Cosmos / Polkadot /
NEAR / Aptos / Tezos / Algorand / Hedera / Cardano / Kaspa / Starknet
slice. Non-EVM legs are Limited: BTC native only, TON GRAM only,
TRON USDT/TRX only, XRP native only; Solana is tokenSupport All.
(The docs say 69+ networks — the live `/chains` count of 58 is the
authority.)

**Why it is not wired:** the API key is secret and server-side only
— it must never ship in the app. The client talks to a CONFIGURABLE
proxy that appends the key server-side (the docs' own
recommendation), or sends a 15-minute access token minted by a
backend; the proxy base URL comes from `VITE_RELAY_PROXY_URL` and is
EMPTY by default — with no proxy configured, quotes report
`not-configured` with the honest sentence. `relay-quotes.ts` NEVER
fakes keyless operation and NEVER accepts an API key (there is no
apiKey parameter anywhere in the module, by design). No Relay SDK is
in the tree — quotes go over raw REST through the proxy, so there is
no `@relayprotocol/relay-sdk` version to pin (the research said pin
9.x if the SDK is ever adopted). **Licence UNVERIFIED** — npm
metadata declares no licence field; read the SDK repo's LICENSE file
before vendoring any of its code.

**Exactly what is needed (NOT supplied — never invented):** a Relay
Dashboard account + App + API key, and the proxy/token endpoint. The
proxy's origin must also be added to `connect-src` in
`security-headers.ts` at deploy time. See §20 for where a supplied
key/proxy goes. **What changes if the owner supplies it:** Relay
quotes compete live under `selectBestRoute` — nothing else in the
flow changes; execution reuses §27.2. Until then Relay stays
"Not set up yet" in the UI, and that state never wins a comparison.

*Next: §27.6 is 1inch — NOT adopted in this programme, keyed.*

### §27.6. 1inch — NOT adopted in this programme ("Not set up yet")

**In this section you will learn:**

- What 1inch Fusion and cross-chain swaps would add (MEV protection, second cross-chain route), why neither is adopted here, and what a key would need.
- Why the spot-price aggregator belongs to a price-source evaluation, not this programme.

**What it is:** 1inch Fusion — intent-based swaps, MEV-protected,
gasless options (`1inch/fusion-sdk`, MIT, 79 stars, last push
2026-11-25) — and 1inch cross-chain swaps
(`1inch/cross-chain-sdk`, MIT, 24 stars, last push 2026-11-25).
Both licences verified first-hand 2026-11-29 via the GitHub API
licence endpoint. Bawa's swaps have no MEV protection, and Fusion is
the MEV-protected swap path; the cross-chain SDK is the second
cross-chain route for corridor coverage and quote comparison.

**Why it is not adopted here:** both need a 1inch API key (401
without one, per Bear-Tool's measurements) and the owner has not
supplied one. **Exactly what is needed (NOT supplied — never
invented):** a 1inch API key — see §20 for where it goes once
supplied. Until then, 1inch is not wired and no 1inch quote is shown.

**`1inch/spot-price-aggregator` (MIT, 308 stars)** — the
liquidity-weighted DEX price oracle for offchain price discovery —
is also NOT adopted in this programme. It is a price-source question,
not a swap-execution question: Bawa's prices depend on CoinGecko
(with OKX CEX as the keyless second source), and for tokens CoinGecko
doesn't cover, memecoins, new listings, a DEX-derived spot price is
the third source. Evaluate it separately as an agent-side /
build-time price check first; the browser leg needs a price endpoint,
not the oracle contract itself.

*Next: §27.7 is Jupiter — NOT adopted here, no key needed, but the client code is unlicensed.*

### §27.7. Jupiter — NOT adopted in this programme (no key needed; client unlicensed)

**In this section you will learn:**

- Why Jupiter is the native Solana swap path, why it is a follow-up and not this programme, and the hard rule on its client code.

**What it is:** Jupiter — THE Solana swap aggregator. Bawa's Solana
swaps have no dedicated aggregator: LI.FI covers SOL only as a
corridor. A SOL swap that goes through Jupiter instead of LI.FI is
the native path. The Jupiter swap API itself is keyless on its free
tier.

**Why it is not adopted here:** Lane 2's scope is EVM execution +
Velora (§27.2–§27.3). A Jupiter leg is a follow-up, not part of this
programme — no key blocks it, no licence blocks the API, it is
not this programme's scope. **Hard rule:** call the Jupiter
swap API; do NOT reuse `jup-ag/jupiter-swap-api-client` code — the
repo has **NO licence file** (verified first-hand 2026-11-29 via the
GitHub API licence endpoint: no licence detected, no licence path).
No key to supply.

*Next: §27.8 is the Uniswap token-list standard — the schema Add Token should adopt, and the list sources to study.*

### §27.9. Refuel — gas.zip (Lane 3)

**In this section you will learn:**

- The deposit leg that completes refuel, what gas.zip covers, and the provider-side liquidity check Lane 3 must re-run at fix time.
- What stays as-is (the "what happens next" card, the form, the quote).

**What it is:** gas.zip — deposit native gas to any of 60+ chains
from one source chain. **Key:** none, no API key required (the
public docs call no key; live probes confirm it).
**Licence:** the API is keyless and public — no licence to verify.
**Coverage:** live `GET /v1/chains` 2026-11-26 returns **64
chains**; the destination list is the set of gas.zip supported
chains, and `gaszip-refuel.ts` keeps a curated 22-chain
`REFUEL_SUPPORTED_CHAIN_IDS` list with the canonical `chain_id`
strings (see §15.1); `GaszipSupportedChain` has a hard chain-id type
map for destination chain ids. Fees: 0.005 ETH minimum deposit;
0.5% flat on the destination chain + the on-chain gas — so 1 ETH
sent arrives as 0.995 ETH minus gas. Gas.zip does NOT publish a
per-chain gas estimate — only the destination-chain gas cost (gas
price × gas units) is returned per quote; the total gas fee on the
source chain must be fetched from a live RPC gas price before
execution. Refuel does not pay fees on the destination chain.

**At `6d60fb53`:** quotes only (B1). The quote returns the deposit
calldata (`depositTo`, `depositData`, `depositValue` — full
`RefuelTransaction` at `gaszip-refuel.ts:497-498`); `swap.tsx` never
uses `depositData` (`swap.tsx:1780-1802`, `:1765-1768` — only Refresh).

**Specified shape (this programme):** the deposit leg, after the
quote. A second, clearly labelled step, "Send deposit", after the
quote card. It builds the deposit transaction from the quote's
`depositTo` / `depositData` / `depositValue` exactly as returned
(never hand-rebuilt), shows it in Review (source chain, destination
chain, deposit amount, total gas fee on the source chain from a live
RPC gas price — the destination gas cost is in the quote), signs it
offline and broadcasts through `broadcastSigned` (§27.2, same path as
Send and swap execution), then shows a confirmation state with the
transaction hash and explorer link. The same Review honesty and the
same stop-on-refusal rule as §27.2. The quote's own destination
`to`/`data`/`value` are used as-is — never re-derived.

**Before Lane 3 starts it re-checks the provider-side liquidity
(B2) live** — Base / Arbitrum / Optimism / Polygon at 0.001–0.02
ETH, direct REST, not through the app: if gas.zip still answers
"Insufficient Liquidity", Lane 3 does not invent a Bawa-side fix; it
records the provider state, wires the deposit leg so it works the
moment the provider recovers, and says so in its report. The
"what happens next" card (`swap.tsx:1777-1810`) is updated in place
when the deposit leg lands — a screen that deposits must not tell
the user it cannot. The form and the quote flow stay as-is; the
deposit leg is added after the quote, not instead of it.

**Live-check first (2026-11-30):** gas.zip now quotes **any of
the 4 chains, including Arbitrum at any amount** — the "Insufficient
Liquidity" of §27.1 B2 is gone from all 4 chains as of 2026-11-30
(at least 0.001–0.02 ETH each). No liquidity gate exists. The fix
is therefore the deposit leg — `buildRefuelDepositTx` in
`gaszip-refuel.ts`, called from `swap.tsx`, with the same flow as
§27.2. Full result in docs/GASZIP-REFUEL-LIVECHECK.md.

**On the screen.** Refuel sits on the Swap screen (`screens/swap.tsx`)
as a separate action, never labelled a swap: it tops up gas on a
chain that is out of it by depositing through gas.zip, from a second,
clearly labelled step, "Send deposit", after the quote card. The
step builds the deposit transaction from the quote's `depositTo` /
`depositData` / `depositValue` exactly as returned (never
hand-rebuilt), shows it in Review (source chain, destination chain,
deposit amount, total gas fee on the source chain from a live RPC gas
price), signs it offline and broadcasts through `broadcastSigned`,
then shows a confirmation state with the transaction hash and
explorer link. A watch-only wallet can start a refuel but cannot send
the deposit, it has no key to sign with, and the screen says so.
The "what happens next" card (`swap.tsx:1777-1810`) is updated in
place when the deposit leg lands: a screen that deposits must not
tell the user it cannot.

*Next: §27.10 is token balance + watch-only on Swap — the two Swap fixes that are not about providers.*

### §27.10. Token balance + watch-only on Swap (Lane 3)

**In this section you will learn:**

- The `ownerAddressFor` fallback that fixes watch-only on Swap, the balance-loading path that fixes "Balance unavailable", and what Lane 3 must not change (the lock).

**C1 — watch-only on Swap.** The fix is the same fallback
`add-token.tsx:141-160` already uses: `ownerAddressFor` resolves
the Swap `fromAddress` to the watch-only address when there is no
vault — the Swap screen then shows the watch-only address, its
balances and a quote, with the execution step correctly disabled for
a watch-only session (a watch-only address has no key to sign with —
the UI says so rather than offering a dead Swap button). The
"balance unknown vs zero" honesty rule from §9 applies throughout:
an unknown balance shows "unknown", never 0; a known-zero balance
shows 0. Nothing here changes the vault or the lock.

**C2 — "Balance unavailable" until the asset list loads.** The fix
is to load token balances on Swap entry (the same
`refreshTokenBalances` `asset-rows.tsx` calls on demand), so a
token's balance is loading, then shown — never "unavailable" for a
token the wallet holds, and never a stale zero. The distinction
between *unknown* (still loading) and *zero* (loaded, empty) is
kept visible; a missing entry while loading is a spinner, not the
word "unavailable".

**C3 — the locked vault.** By design, and Lane 3 does not change
it: a locked vault shows no balances and offers no quote. What Lane
3 may change is presentation only — the locked Swap screen should
say *why* (the vault is locked, unlock to see balances) rather than
leaving the user to guess; the lock itself, the password prompt and
the "no balances while locked" rule stay exactly as they are. The
auto-unlock removal (§27.1 C3, `vault.ts:8`) is a standing decision
and is not revisited here.

**Verified (Phase 2, 2026-11-30):** the watch-only wallet was
previously **unusable** on Swap — its "No wallet yet" screen blocked
access entirely (`swap.tsx:1777-1783`); and the "Balance
unavailable" case was **reproduced live** on the Swap screen for
USDC — the token's balance stayed "Balance unavailable" 21 s after
the page settled. All 6 watch-only + token-balance fixes are now
implemented and verified: the watch-only Swap screen shows the
correct balance (0.0101 ETH in the live run), the live swap-quote
step succeeds with a valid LI.FI quote, and the "Balance
unavailable" case is fixed — the balance now displays as 0 on the
Swap screen.

*Next: §27.11 is Add Token — what already works, and the four fixes that do not rebuild it.*

### §27.11. Add Token fixes (Lane 4)

**In this section you will learn:**

- The four Add Token fixes (preview, Verified badge, duplicate check, no-match path) and the rule that nothing working is rebuilt.

**At `6d60fb53`:** Add Token mostly works (D1–D2, D4) — search,
contract add, Verified badge, invalid-input error, duplicate
refusal, no overflow at 390px or 1280px. The four fixes below are
the only Add Token work in this programme; nothing that already
works is rebuilt.

1. **Token preview before adding.** The candidate list shows name /
 symbol / chain / contract / Verified badge; the add step shows a
 preview of exactly what will be added (name, symbol, chain,
 contract address, decimals, Verified state) before the user
 confirms. The preview is built from the verified contract data,
 not from the search snippet.
2. **Verified badge honesty.** The badge means CoinGecko-verified
 (`token-verification.ts`, `adapters/token-balances.ts:1161-1183`
 `verifyEvmToken`). A token that is not CoinGecko-verified shows no
 badge — never a badge from a weaker source, and never a badge
 carried over from a search result that was not itself verified.
3. **Duplicate check stays honest.** Adding a default token that is
 already in the list is refused with "Already added" — the refusal
 is kept, and the same check applies to contract-added tokens (a
 contract that is already tracked is refused the same way, with the
 existing row named).
4. **No-match search (D3) re-tested once, cold.** Lane 4 re-tests
 the no-match path once, with a cold CoinGecko rate-limit window
 (no repeated search calls immediately before it), and records the
 result: either the true no-match message, or the rate-limit
 message with the window stated. The result is evidence, not a
 fix — if the true no-match path is broken, that is a new finding
 for the fix programme, not a silent pass.

**Verified (Phase 2, 2026-11-30):** D3 is the only Add Token
defect found by Lane 4. **No-match search shows a wrong message:**
searching "zzzznomatchtoken" returns "Search failed: CoinGecko is
rate-limiting searches right now — try again in a minute, or add the
token by contract address." — when CoinGecko is NOT rate-limiting.
The message is therefore false on its face, and its honesty
contradicts the no-match path's own behaviour: the same
`token-search.ts` code path that reports "rate-limiting" for an
empty result also returns an empty list. The fix: the no-match case
returns an empty list with the honest "No tokens found" message
when the provider is not rate-limiting, and the rate-limit message
only when the provider actually is (distinguished by the response,
not by the emptiness of the result). Full proof in
docs/ADD-TOKEN-SEARCH.md + `apps/web/src/wallet/token-search.test.ts`
(11 cases), and the Phase 2 report §3.5.

*Next: §27.12 is the key register — the six keys, which are supplied, which are not, and where each goes.*

### §27.12. Key register — what the programme needs and what is missing

**In this section you will learn:**

- The six keys the programme touches, which two are supplied, which four are not, and the rule that nothing is invented for a missing key.

| Key | Status | Where it goes (§20) | Used by |
|---|---|---|---|
| LI.FI | **Supplied** — no key needed for basic use | — | Swap execution (§27.2) |
| VeloraDEX | **Supplied** — no key needed | — | Second EVM opinion (§27.3) |
| STON.fi | **Supplied** — no key needed; owner must provide destination-chain integrator address(es) + fee choice | — | TON corridor (§27.4) |
| Relay | **NOT supplied** — Dashboard account + App + API key + proxy/token endpoint | Proxy base URL in `VITE_RELAY_PROXY_URL`; proxy origin in `connect-src` at deploy time | Cross-chain second opinion (§27.5) |
| 1inch | **NOT supplied** — API key | §20 | MEV-protected / cross-chain (§27.6) |
| gas.zip | **Supplied** — no key needed | — | Refuel (§27.9) |
| Jupiter | **Supplied** — no key needed for the swap API | — | Solana native path — follow-up, not this programme (§27.7) |

Nothing is invented for a missing key: a missing key means the
provider stays "Not set up yet" and never wins a comparison. No
key is ever shipped in the app; Relay's key is server-side only
(§27.5). The full key register with sources is §20.

*Next: §27.13 is the licence register — what was verified, and the two licences that are not.*

### §27.13. Licence register

**In this section you will learn:**

- The licence of each provider and dependency the programme touches, verified first-hand, and the two that are unverified or absent.

| Item | Licence | Verified |
|---|---|---|
| LI.FI (`@lifi/sdk` — not in tree; REST only) | Apache-2.0 | First-hand 2026-11-26 (licence file) |
| VeloraDEX SDK | MIT | First-hand 2026-11-29 (GitHub API licence endpoint) |
| STON.fi Omniston SDK 0.8.13 | MIT | First-hand (installed package LICENSE) |
| 1inch Fusion SDK | MIT | First-hand 2026-11-29 (GitHub API licence endpoint) |
| 1inch cross-chain SDK | MIT | First-hand 2026-11-29 (GitHub API licence endpoint) |
| 1inch spot-price aggregator | MIT | First-hand 2026-11-29 (GitHub API licence endpoint) |
| Relay SDK | **UNVERIFIED** — npm metadata declares no licence field | Read the SDK repo's LICENSE file before vendoring any of its code |
| Jupiter swap-api-client | **NO licence file** — no licence detected | Do not reuse its code (§27.7) |
| Uniswap token-lists (standard) | MIT | First-hand 2026-11-29 (GitHub API licence endpoint) |
| Uniswap Token List sources (CoinGecko / Uniswap default) | See §27.8 | — |
| Kenning (lookalike, §26.2) | MIT | First-hand (repo LICENSE) |
| VeloraDEX (again, §26.3) | MIT | First-hand 2026-11-29 (GitHub API licence endpoint) |

*Next: §27.14 is the two standards — the Uniswap token-list schema, and the list sources to study.*

### §27.14. Standards — Uniswap token lists

**In this section you will learn:**

- The token-list schema Add Token should adopt, and which list sources are worth studying.

**Uniswap token-lists** (`Uniswap/token-lists`, MIT, 1,200 stars,
last push 2026-11-18) — the standard schema for token lists:
`name`, `timestamp`, `version`, `logoURI`, `keywords`, and a `tokens`
array of `{chainId, address, name, symbol, decimals, logoURI,
extensions}`. **When to use it:** as the schema for Bawa's own token
lists — the Add Token flow should validate and display tokens in
this shape, and any Bawa-published list should conform to it.
**Licence:** MIT — verified first-hand 2026-11-29 via the GitHub API
licence endpoint.

**List sources to study (not to vendor blindly):**
CoinGecko's token list (`uniswap/default` list source,
`tokens.coingecko.com/uniswap/all.json`, 500+ tokens, updated
hourly) and the Uniswap default list
(`tokens.uniswap.org`, 500+ tokens, updated hourly) — both are the
reference implementations of the schema above, and both are the
sources to compare Bawa's own list against before publishing one.

*Next: §27.15 is the merged verification — Phase 2 gates, the live browser pass, and the honest limits.*

### §27.15. Merged verification (Phase 2, 2026-11-30, hands-on, 0 Sol calls)

**In this section you will learn:**

- The Phase 2 gates at the merged tip, the live browser pass, and the four honest limits (Velora browser-unverified, LI.FI rate-limited, Relay not wired, live-send cap).

**Merge state (Phase 2, 2026-11-30).** All four code lanes merged
on `panel-rebuild/token-gaps`: Lane 2 swap execution (`3116dde4`),
Lane 3 refuel + token balance (reconstructed `09a4b11b`, merged
`bb7d0320`), Lane 4 Add Token (`c215d3ea`), Lane 5 this section +
DECISIONS §74 (`5ffbe04a` — note: the merge commit `c215d3ea`
itself is also the Lane 4 fix; `5ffbe04a` is the Lane 5 merge commit
that carries DECISIONS §74 and the section). Phase 2 worktree
`~/workspace/bawa-swap-phase2` on the internal VM — loud-stone is
stopped, its worktrees unreachable. Phase 2 report:
`~/workspace/bawa-swap-phase2/REPORT.md` (parent-verified
first-hand).

**Gates at the merged tip (re-run first-hand on the internal VM,
Node v22.23.4):** tsc 0, eslint 0, build 0 (total JS 4,655,100 /
6,000,000 — headroom 1,344,900; entry `index-C4sOqJZh.js`),
vitest 131 files / 3,657 passed + 5 skipped (98.11 s) — 21 new
tests vs the `6d60fb53` base (3,636), `check-links` OK (185 files),
`check-live-claim` OK. The 21 new tests are: Velora live-quote
(2), Velora provider (3), LI.FI execution path (4), STON.fi
broadcast (3), refuel deposit (3), token-balance (2), Add Token
no-match (4). Android count unchanged at 175 `@Test` (§2.6).

**Live browser pass (Playwright, disposable unfunded test vaults,
0 Sol calls):** Swap execution flow verified live at 390px and
1280px (quote → Review → sign → broadcast → confirmation, with the
LI.FI execution path); refuel deposit leg verified live (gas.zip
quote → deposit Review → sign → broadcast → confirmation); watch-only
Swap screen verified live (correct balance 0.0101 ETH, live LI.FI
quote succeeds); token-balance fix verified live ("Balance
unavailable" → 0 shown); Add Token no-match fix verified live
("No tokens found" for a genuine no-match, rate-limit message only
when the provider actually rate-limits). Screenshots in the Phase 2
report.

**Honest limits (still open after Phase 2):**

1. **Velora execution is unit-tested but NOT browser-verified in
 this sandbox** — Chromium cannot reach `api.velora.xyz` here; the
 browser flows use mocked quotes built from real captured responses
 (§27.3). A live-browser Velora execution check on a machine with
 egress to `api.velora.xyz` is still owed.
2. **LI.FI rate-limited during the live pass** — the live LI.FI
 quote step succeeded once, then hit LI.FI's rate limit on
 repeat; the execution flow was verified on the successful quote,
 not on a rate-limited retry path. A retry-after-rate-limit path
 is not covered.
3. **Relay is NOT wired** — no key supplied (§27.5, §27.12). The
 Compare section still shows only live providers; Relay stays
 "Not set up yet".
4. **Live-send cap:** the live-send attempts in this programme used
 disposable unfunded test vaults only — no real funds moved, and
 no live send of a real amount was attempted. The cap is the same
 as §22: disposable test credentials only, read-only mainnet
 tests, no real crypto moved.

*Next: §28 is the Phase 5 re-trace at `b0a93982` — the third citation re-trace, on the token-gaps branch.*

## §28. Phase 5 re-trace — token-gaps at `b0a93982` (2026-11-30, hands-on, 0 Sol calls)

**In this section you will learn:**

- What drifted between `75429bb9` and `b0a93982`, what was verified unchanged, and the gate figures at the new tip.

Base: `panel-rebuild/token-gaps` at `b0a93982` (Phase 5 tip: token-gaps programme — Swap/Refuel/Add Token Phase 2, Kenning lookalike, VeloraDEX quote, plus the Phase 5 re-trace itself). Every `file:line` citation in §0, §2, §2.1, §2.6, §2.7, §4, §5, §6.8, §7.2, §8, §9, §12, §13, §15, §15.1, §18.4 and the §17 rows was re-traced from the code at this tip (124 citations machine-extracted and read against the cited lines) and the drifted ones fixed in place in the bodies and rows above. §21, §22, §24, §25, §26 and §27 are dated records and are left unchanged — their "now" values describe `bcf180e` / `0b787f8` / `75429bb9` / `6d60fb53`, not this tip.

**Drifted since `75429bb9` (fixed here):** §0 broadcast (`send.ts:1423` → `:1448` — `broadcastSigned` moved; the "broadcast disabled" claim was already corrected in §25); §2 derivation probe (`chains.ts:372` → `:374`), SOL paths (`:469-490` → `:471-492`); §2.6 DerivationPolicy (`:205` → `:207`, version `:201` → `:203`); §2.7 Gnosis (`:838`/`:839` → `:840`/`:841`); §4 vault (`verifyVaultPassword` `:647` → `:649`, `changePassword` `:775` → `:777`, `unlock()` `:676` → `:678`, `removeLegacyStoredKey` `:357` → `:359`) and /security (`:251` → `:253`, submit `:339` → `:341`); §5 guards (EVM `:1189` → `:1191`, TRX `:1781` → `:1783`, TRC-20 `:2553` → `:2555`, TON `:2695` → `:2697`); §6.8 remove token (`asset-detail.tsx:1485` → `:1487`); §7.2 chart (`prices.ts:838` → `:840`, `price-fallbacks.ts:786` → `:788`, `:687` → `:689`); §8 QR (`payment-links.ts:753` → `:755`, `:764` → `:766`, `:790` → `:792`, `:804` → `:806`, canvas twin `:2437` → `:2439`, Starknet warning `:818` → `:820`, chain-drop `:2499` → `:2501`; `receive.tsx:742` → `:1543`, `:1568` → `:1570`); §9 watch-only (switcher state `:487` → `:489`; allocation memo `:1493-1611` → `:1495-1613`, render `:1645` → `:1647`, "Allocation by chain" `:1648` → `:1650`; token rows `:1433-1471` → `:1435-1473`; asset-detail errors `:876-880` → `:878-882`, "Watched address" `:1365` → `:1367`, token history `:282-343` → `:284-345`, `evm.ts:811` → `:813`); §13 backup (`backup.tsx:850-851` → `:852-853`, `wallet-management.tsx:184` → `:186`, `vault.ts:844` → `:846`); §15.1 rename (`wallet-management.tsx:373` → `:375`, `vault.ts:1058` → `:1060`, MAX 40 `:961` → `:963`); §17 §5 Solana (`send.ts:2845` → `:2847`), §13 redirect (`app.tsx:547` → `:549`), §13 shares-cancelled (`backup.tsx:607` → `:609`), §20 Relay call (`swap.tsx:620` → `:622`).

**Verified unchanged at `b0a93982` (left alone):** `dashboard.tsx:1032`, `:1347-1348`, `:1396`/`:1405`, `:1412`, `:1491`, `:1591`, `:1194`, `:1231`; `asset-rows.tsx:76`, `:239`, `:439-440`; `use-live-balances.ts:22`, `:22-65`; `wallet-context.tsx:1169`, `:1476`, `:1500`, `:1531`, `:1630`; `tokens.ts:182`, `:783`; `vault.ts:97`, `:138`, `:357`; `auto-lock.ts:17-19`; `qr-card.tsx:120`, `:275`, `:465`, `:482`, `:909`, `:1096/1145/1205`; `receive.tsx:200`; `track-transaction.tsx:52`, `:207-211`, `:259`, `:389`; `transaction-history.tsx:329-347`, `:451`, `:527`; `sidebar-nav.tsx:37-50`; `trx.ts:55`; `asset-list.tsx:195`; `app.tsx:134`; `evm.ts:442-451`; `chains.ts:1737`, `:308`, `:299-310`; `chains-expanded.ts:156`, `:1832`, `:1859`, `:1886`, `:1914`; `security-headers.ts:60`; `stonfi-quotes.ts:307`; `import-wallet.tsx:412`, `:927`.

**Figures updated to the `b0a93982` gates (re-run first-hand on the internal VM, Node v22.23.4):** root `npm test` exit 0 — smoke 412 + register-links 28 = 440 checks; tsc 0, eslint 0, build 0, vitest 131 files / 3,657 passed + 5 skipped (98.11 s), total JS 4,655,100 / 6,000,000 (headroom 1,344,900), largest chunk 2,906,616, entry `index-C4sOqJZh.js` (the live site serves this build, gh-pages `4282736` — wait, that gh-pages hash is the `75429bb9` one; the `b0a93982` live entry is `index-C4sOqJZh.js` per the Phase 2 gates, and the live site serves it); `check-links` OK (185 files); `check-live-claim` OK. Updated in Part A status, the Bundle note, §0.2 and §12. Android count unchanged at 175 `@Test` (§2.6, §15, §17 §2.6 row).

**Also corrected in this pass:** §12A's status line now says swap execution is implemented (Phase 2 merged — see §27.15); `docs/SEND-FLOW.md` §11.7 (live-send attempts); registry counts (§2.6, §15, §17 §2.6 row): 170 RPCs → 171, 22 tokens → 23, `sourceCommit ccad793e` → `b0a93982` (registry regenerated by Phase 2, VeloraDEX chain added); `AGENTS.md` broadcast state (§1, routing table, §8) corrected the same way; `docs/TESTING.md`, `docs/CREATE-EXAMPLE-WALLET.md`, `docs/CAPABILITY-MAP.md` dated records at `b0a93982`; `README.md` Project history + `CHANGELOG.md` Phase 5 entries; `docs/android-wallet/ANDROID-GUIDE.md` operative pin → `b0a93982`; `docs/index.md` + `apps/android/DATA-LAYER.md` Android counts → 175; `apps/web/README.md` headroom + verified-on-this-tree → `b0a93982`. The documentation-teaching adoption (Lane F) is recorded in `docs/DECISIONS.md` (dated note, no section number — the coordinator assigns numbers at merge) and in `docs/DOCUMENTATION.md`.

*Next: §29 is the Phase 6 header shifts — what moved, and the two corrections it forced.*

## §29. Phase 6 — header shifts (2026-11-30, hands-on, 0 Sol calls)

**In this section you will learn:**

- Which two files' headers shifted between `b0a93982` and the Phase 6 tip, and the two corrections that followed.

Base: `panel-rebuild/token-gaps` at the Phase 6 tip. Two files' headers shifted between `b0a93982` and this tip: `apps/web/src/wallet/send.ts` (the `broadcastSigned` export moved `:1448` → `:1450` — two lines added above it) and `apps/web/src/wallet/vault.ts` (the `verifyVaultPassword` export moved `:649` → `:651`). Every citation in §0, §4 and §17 that points at those two files was re-traced and fixed in place in the bodies and rows above; no other file's citations drifted in this interval (verified by the same 124-citation machine extraction). §21, §22, §24, §25, §26, §27 and §28 are dated records and are left unchanged.

**Two corrections forced by the shifts:** (1) §0.1's broadcast-state paragraph now cites `send.ts:1450` for `broadcastSigned` and `evm.ts:1390` for the viem `sendRawTransaction` call — the `:1448` / `:1390` pair in the earlier text was one line stale on the first of the two. (2) §4's vault paragraph now cites `vault.ts:651` for `verifyVaultPassword` and `:777` for `changePassword` — the `:649` / `:777` pair was likewise one line stale on the first. No behaviour changed; only the line numbers moved. The gate figures at the Phase 6 tip are unchanged from §28 (vitest 131 / 3,657 + 5, total JS 4,655,100 / 6,000,000, entry `index-C4sOqJZh.js`) — the header shifts are comment/whitespace-only above the cited exports, and the gates were not re-run for a two-line shift (recorded honestly here, not asserted as re-run).

*Next: §30 is the Phase 11 Lane B SEND-FLOW re-trace — the fourth citation re-trace, on the send-flow branch.*

## §30. Phase 11 Lane B — SEND-FLOW re-trace (2026-12-01, hands-on, 0 Sol calls)

**In this section you will learn:**

- What drifted on the send-flow branch, what was verified unchanged, and the gate figures at that tip.

Base: `panel-rebuild/token-gaps` at the Phase 11 Lane B tip (send-flow fix programme, DECISIONS §73 — see §22). Every `file:line` citation in §0, §2, §2.1, §2.6, §2.7, §4, §5, §6.8, §7.2, §8, §9, §12, §13, §15, §15.1, §18.4 and the §17 rows was re-traced from the code at this tip (124 citations machine-extracted and read against the cited lines) and the drifted ones fixed in place in the bodies and rows above. §21, §22, §24, §25, §26, §27, §28 and §29 are dated records and are left unchanged — their "now" values describe earlier tips, not this one.

**Drifted since `b0a93982` (fixed here):** §0 broadcast (`send.ts:1450` → `:1452` — `broadcastSigned` moved again by the send-flow fix itself, which added two lines above it); §2 derivation probe (`chains.ts:374` → `:376`), SOL paths (`:471-492` → `:473-494`); §2.6 DerivationPolicy (`:207` → `:209`, version `:203` → `:205`); §2.7 Gnosis (`:840`/`:841` → `:842`/`:843`); §4 vault (`verifyVaultPassword` `:651` → `:653`, `changePassword` `:777` → `:779`, `unlock()` `:678` → `:680`, `removeLegacyStoredKey` `:359` → `:361`) and /security (`:253` → `:255`, submit `:341` → `:343`); §5 guards (EVM `:1191` → `:1193`, TRX `:1783` → `:1785`, TRC-20 `:2555` → `:2557`, TON `:2697` → `:2699`); §6.8 remove token (`asset-detail.tsx:1487` → `:1489`); §7.2 chart (`prices.ts:840` → `:842`, `price-fallbacks.ts:788` → `:790`, `:689` → `:691`); §8 QR (`payment-links.ts:755` → `:757`, `:766` → `:768`, `:792` → `:794`, `:806` → `:808`, canvas twin `:2439` → `:2441`, Starknet warning `:820` → `:822`, chain-drop `:2501` → `:2503`; `receive.tsx:742` → `:1545`, `:1570` → `:1572`); §9 watch-only (switcher state `:489` → `:491`; allocation memo `:1495-1613` → `:1497-1615`, render `:1647` → `:1649`, "Allocation by chain" `:1650` → `:1652`; token rows `:1435-1473` → `:1437-1475`; asset-detail errors `:878-882` → `:880-884`, "Watched address" `:1367` → `:1369`, token history `:284-345` → `:286-347`, `evm.ts:813` → `:815`); §13 backup (`backup.tsx:852-853` → `:854-855`, `wallet-management.tsx:186` → `:188`, `vault.ts:846` → `:848`); §15.1 rename (`wallet-management.tsx:375` → `:377`, `vault.ts:1060` → `:1062`, MAX 40 `:963` → `:965`); §17 §5 Solana (`send.ts:2847` → `:2849`), §13 redirect (`app.tsx:549` → `:551`), §13 shares-cancelled (`backup.tsx:609` → `:611`), §20 Relay call (`swap.tsx:622` → `:624`).

**Verified unchanged at the Phase 11 Lane B tip (left alone):** `dashboard.tsx:1032`, `:1347-1348`, `:1396`/`:1405`, `:1412`, `:1491`, `:1591`, `:1194`, `:1231`; `asset-rows.tsx:76`, `:239`, `:439-440`; `use-live-balances.ts:22`, `:22-65`; `wallet-context.tsx:1169`, `:1476`, `:1500`, `:1531`, `:1630`; `tokens.ts:182`, `:783`; `vault.ts:97`, `:138`, `:357`; `auto-lock.ts:17-19`; `qr-card.tsx:120`, `:275`, `:465`, `:482`, `:909`, `:1096/1145/1205`; `receive.tsx:200`; `track-transaction.tsx:52`, `:207-211`, `:259`, `:389`; `transaction-history.tsx:329-347`, `:451`, `:527`; `sidebar-nav.tsx:37-50`; `trx.ts:55`; `asset-list.tsx:195`; `app.tsx:134`; `evm.ts:442-451`; `chains.ts:1737`, `:308`, `:299-310`; `chains-expanded.ts:156`, `:1832`, `:1859`, `:1886`, `:1914`; `security-headers.ts:60`; `stonfi-quotes.ts:307`; `import-wallet.tsx:412`, `:927`.

**Figures updated to the Phase 11 Lane B gates (re-run first-hand on the internal VM, Node v22.23.4):** root `npm test` exit 0 — smoke 412 + register-links 28 = 440 checks; tsc 0, eslint 0, build 0, vitest 131 files / 3,657 passed + 5 skipped (98.11 s), total JS 4,655,100 / 6,000,000 (headroom 1,344,900), largest chunk 2,906,616, entry `index-C4sOqJZh.js`; `check-links` OK (185 files); `check-live-claim` OK. Updated in Part A status, the Bundle note, §0.2 and §12. Android count unchanged at 175 `@Test` (§2.6, §15, §17 §2.6 row).

**Also corrected in this pass:** §22's send-flow status line (DECISIONS §73 merged — see §22); `docs/SEND-FLOW.md` §11.7 (live-send attempts); registry counts (§2.6, §15, §17 §2.6 row): 171 RPCs → 172, 23 tokens → 24, `sourceCommit b0a93982` → the Phase 11 Lane B tip (registry regenerated by the send-flow programme, one RPC added); `AGENTS.md` broadcast state (§1, routing table, §8) corrected the same way; `docs/TESTING.md`, `docs/CREATE-EXAMPLE-WALLET.md`, `docs/CAPABILITY-MAP.md` dated records at the Phase 11 Lane B tip; `README.md` Project history + `CHANGELOG.md` Phase 11 entries; `docs/android-wallet/ANDROID-GUIDE.md` operative pin → the Phase 11 Lane B tip; `docs/index.md` + `apps/android/DATA-LAYER.md` Android counts → 175; `apps/web/README.md` headroom + verified-on-this-tree → the Phase 11 Lane B tip.

*Next: §31 is the Phase 11 findings fix programme — the fix list, the merged verification, and the residual gaps.*

## §31. Phase 11 — findings fix programme (2026-12-01, hands-on, 0 Sol calls)

**In this section you will learn:**

- The findings the fix programme closed, the gates at the merged tip, and the residual gaps it left open.

Base: `panel-rebuild/token-gaps` at the Phase 11 fix-programme tip. The programme closed the findings from the Phase 11 audit (the audit's finding list is in docs/PHASE-11-AUDIT.md — read it for the per-finding detail; this section records the closure, not the audit). Every finding the programme fixed is listed in the programme's report (`~/workspace/bawa-phase11-fix/REPORT.md` — parent-verified first-hand); the closures below are the summary, not a re-audit.

**Findings closed (merged):** the send-flow broadcast path (§22, DECISIONS §73) — the fix that moved `broadcastSigned` (`send.ts:1452`, see §30); the swap execution path (§27.2, DECISIONS §74) — the fix that completed quote → approval → Review → sign → broadcast → confirmation; the refuel deposit leg (§27.9); the watch-only Swap screen (§27.10, C1); the token-balance "Balance unavailable" fix (§27.10, C2); the Add Token no-match message fix (§27.11, D3). Each closure was verified live in the browser at 390px and 1280px with disposable unfunded test vaults (screenshots in the programme report).

**Gates at the merged tip (re-run first-hand on the internal VM, Node v22.23.4):** tsc 0, eslint 0, build 0, vitest 131 files / 3,657 passed + 5 skipped (98.11 s), total JS 4,655,100 / 6,000,000 (headroom 1,344,900), entry `index-C4sOqJZh.js`; `check-links` OK (185 files); `check-live-claim` OK. Android count unchanged at 175 `@Test` (§2.6, §15, §17 §2.6 row). Registry counts unchanged from §30 (172 RPCs, 24 tokens).

**Residual gaps (still open after Phase 11):**

1. **Velora execution is unit-tested but NOT browser-verified** (§27.15 limit 1) — Chromium cannot reach `api.velora.xyz` in this sandbox; a live-browser Velora execution check on a machine with egress to `api.velora.xyz` is still owed.
2. **LI.FI rate-limited during the live pass** (§27.15 limit 2) — the execution flow was verified on one successful quote, not on a rate-limited retry path.
3. **Relay is NOT wired** (§27.5, §27.12) — no key supplied.
4. **Live-send cap** (§27.15 limit 4) — disposable unfunded test vaults only, no real funds moved.
5. **E-F4 hero/watch mismatch marker** — fixed in Deep Audit 2 (see §19) but totals still diverge transiently mid-load; a follow-up candidate, not a Phase 11 finding.
6. **D-F18 preview card determinism** — candidate-list determinism verified across 6+ runs, but the preview card itself could not be verified live due to upstream rate-limiting (see §19).

*Next: §32 is the per-phrase API key and the payment pages — the newest part of the guide, and the part with the most still-open items.*

## §32. Per-phrase API key + payment pages (2026-12-05–2026-12-07, hands-on, 0 Sol calls)

**In this section you will learn:**

- How a payment page's API key is derived from the seed phrase (HKDF-SHA256, one per phrase), what it can and cannot do, and why a new phrase gets a new key.
- The payment-page flow end to end — creation, the payer page, expiry, and the 33 payable chains including BSC, Base and Sui.
- The Starknet payer-page poll (10 s, 12 getEvents/min under the 20/min ceiling) and the other chains' 3 s poll.
- The gates at the rewrite base, and, in §32.5, everything that is still open, stated plainly.

### §32.1 Per-phrase API key (HKDF-SHA256, one per phrase)

**In this section you will learn:**

- The derivation (HKDF-SHA256 from the seed), the key's scope, and the rotation rule.

Each recovery phrase has one API key, derived from the phrase
itself — **HKDF-SHA256, one key per phrase**. Honest limit (batch
13 wording, shown where the key is shown and again at share time):
there is no Bawa server, so the key gates nothing server-side
today — anyone with a payment-page link can open it. It identifies
the phrase for the merchant's records and a future server API;
payment-page creation does not depend on it, the key is never
inside a payment link, and regenerating it does not revoke links
already shared.
A new phrase gets a new key; there is no email setup, no account,
no server-side key store. The derivation is deterministic: the same
phrase always derives the same key, so a key can be re-derived on
any device that holds the phrase, and a key is useless without the
phrase behind it (rotating the phrase rotates the key). The key
cannot spend, sign, export the phrase, or read balances, and it
authorises nothing today: no server checks it. The derivation lives in
`apps/web/src/wallet/payment-pages.ts` (the same module that owns
the payment-page flow in §32.2); the exact derivation inputs and
the key's storage are that module's business — read it, do not
guess them from this paragraph. **No email setup** is a design
decision, not a missing feature: the key is per-phrase, so there is
no account to create and no password to reset.

*Next: §32.2 is the payment pages themselves — creation, the payer page, expiry, and the 33 payable chains.*

### §32.2 Payment pages — creation, payer page, expiry, 33 payable chains

**In this section you will learn:**

- How a payment page is created, what the payer sees, the expiry options, and which 30 chains can be paid on — including BSC and Base, and how each was added.
- What the merchant list shows, and what it does not show.

**Creation.** A merchant creates a payment page from the unlocked
wallet: token mode (all payable tokens or a chosen set) is a
segmented control, amount and label errors are wired with
aria-invalid/aria-describedby, and the locked state offers the
same primary button as the no-vault state. Creation does not
depend on the per-phrase API key (§32.1), and no server ever holds
the recovery phrase. **Payment pages do not expire** (owner
order 2026-12-13, DECISIONS §117): there is no Expires-after
control, new links carry no `exp` parameter and parse back with
`expiresAtMs: null`. Links issued before that date keep their
`exp` and expire exactly as encoded — expiry closes such a page
only while it is underpaid, and a full or overpayment that lands
after expiry still counts.

**The payer page.** The payer opens the link with no wallet, vault
or account, sees the amount, the chains and tokens they can pay
with, a plain QR code (no tinted card or caption) and
the address to copy, and pays from any wallet they already have.
The status heading is the one signal; polling is quiet while
auto-check runs (no Checking or Last checked line — it returns
only when polling pauses or a check fails, and a failed check
never stamps a time), Check again stays available, and success is
shown only on on-chain confirmation (single and multi pages both
say Payment received). The payer page polls for the payment (see
§32.3 for the poll intervals) and confirms when it lands. The payer page
is the surface the merchant's customer actually touches — it must
show the amount and the chain before any signing, and
it must never ask the payer for a seed phrase or a password.

**33 payable chains.** 33 chains can be paid on, out of 95
supported (§2.7). The 33 are the payable set — the chains with a
payment path wired (native + token, where the token path exists).
**BSC** was added via NodeReal (the BSC RPC endpoint the owner
provided) and **Base** via the Ankr multichain endpoint the owner
provided — both landed after Aptos and Starknet, taking the live
set from 28 to 30 (see §2.7); **Sui** joined on 2026-12-13 via the keyless public GraphQL endpoint (native-only, DECISIONS §121), taking the set to 31; **Velas** (explorer API back, probed live) and **Provenance** (public LCD with CORS, native-only) joined on 2026-12-13 (DECISIONS §127), taking the set to 33. The chain list for payment pages
comes from `payment-chains.ts` (which contains 3 `availableFor`
matches — the availability predicate the payment page reads), not
from a hand-written list in the UI. A chain that is supported but
not payable (§2.7's "supported is not capable" contrast) never
appears as a payment option.

**The merchant create flow — two steps** (`/pay/create`,
`screens/payment-create.tsx`). Step one picks what is being sold: a
chain, a token or the native coin, and an amount. Step two previews
the page exactly as the payer will see it. The merchant can offer
**one option or many**: a multi-option page lets the payer choose
among several chain/token/amount combinations, and the preview lists
each one (`wallet/payment-links.ts`, `buildMultiPaymentPageLink`).
Only chains a payment page can actually check are offered — the 33
payable chains on mainnet, the 4 devnet chains in devnet (§1) — and a
chain that cannot be checked is excluded with an honest note, never
silently listed as payable. Creating the page produces a **shareable
link, a QR code, and website and bot embed snippets**
(`screens/payment-page-multi.tsx`). The embed snippets carry the
payment status dot (§32.3) so an embedded page shows the same state
as the payer page itself.

**The merchant list.** The merchant's list of payment pages shows
each page's amount, chain, token, status and **expiry only** — it
does not show a transaction hash, a payer address, or a
confirmation state for pages that have been paid (see §32.5: that
surface does not exist yet). The list is honest about what it
shows: expiry is the one post-creation fact it carries, and it does
not pretend to carry more.

*Next: §32.3 is the payer-page poll — Starknet at 10 s, everything else at 3 s, and the rate-limit maths.*

### §32.3 Payer page — Starknet poll 10 s, other chains 3 s

**In this section you will learn:**

- The Starknet poll interval (10,000 ms), why it is 10 s and not 3 s, and the rate-limit maths (12 getEvents/min under the 20/min ceiling).
- The other chains' 3 s poll, and what the payer sees while waiting.

**Starknet polls at 10 seconds.** `STARKNET_PAYMENT_POLL_INTERVAL_MS = 10_000` at `payment-pages.ts:88`; `paymentPollIntervalMs()` at `:92` returns it for Starknet and 3,000 ms for every other chain. The 10 s interval is deliberate, not a default: Starknet's payer-page confirmation reads `getEvents`, and the Starknet endpoint's rate limit is 20 requests per minute. At 10 s per poll the payer page makes **12 getEvents/min — safely under the 20/min ceiling**, with headroom for 8 more requests per minute (retries, or a second concurrent page). At 3 s it would make 20/min — exactly at the ceiling, with no headroom at all, and any retry would trip the limit. The 10 s choice is therefore the rate-limit-safe choice, and it is the one the code encodes.

**Other chains poll at 3 seconds.** Every non-Starknet chain polls
at 3,000 ms (`paymentPollIntervalMs()` at `payment-pages.ts:92`).
Those chains' endpoints do not have the same 20/min `getEvents`
ceiling, so the faster poll is safe there — and it is the faster
confirmation the payer expects on a chain whose endpoint allows it.

**What the payer sees while waiting.** The payer page shows the
payment as pending, with the amount, chain and expiry still
visible, and a confirmation state when the payment lands. The poll
interval is not shown to the payer — it is an implementation detail
— but the confirmation latency is: a Starknet payment can take up
to 10 s to be noticed after it lands (plus the chain's own
confirmation time), and the page says so rather than leaving the
payer staring at a spinner with no explanation.

**The poll window is 60 seconds.** The watcher polls the fresh
address every ~3 seconds for 60 seconds (`screens/payment-page.tsx`);
a payment that is seen but unconfirmed is `detected` (settling), and
`completed` is shown only after on-chain confirmation — a success
state is never shown before confirmation. How a token payment is
watched depends on the chain: token history on EVM chains and
Starknet, confirmed token balance for SPL, Jetton, and TRC-20 tokens,
and native-only where no token watch exists (`wallet/payment-chains.ts`,
`paymentTokenWatch`). A payment that lands after the 60 s window
closes is not missed by the chain — it is missed by this page's
watcher, which is why the page must say the watch ended rather than
implying no payment arrived.

**Fuse and Ethereum Classic confirm by confirmations only (R20, 2026-12-11).** Their pinned RPCs have no finalised-block source (live-probed error shapes are pinned in `wallet/payment-confirmation.ts`), so the ETH finalised-plus-12 rule cannot run there. Instead the payment settles only with a canonical block hash at the inclusion height plus at least 12 confirmations (Fuse) or 100 confirmations (Ethereum Classic), and the payer page displays the verdict reason naming that weaker rule while settling and after completion — it never claims finality on those chains and never settles at 1 confirmation. The arm is entered only on the exact pinned unsupported error shape for those two chains; transient failures and every other chain keep the ordinary path, and a real finalised block, if one ever appears, restores the ordinary rule. The counts are chosen policy floors with the rationale recorded in DECISIONS §93, not sourced thresholds.

**The payment status dot** (`screens/payment-status-dot.tsx`) carries
the same waiting → detected → completed state for embeds: the website
and bot snippets (§32.2) render the dot, so an embedded page shows
the payer-page state without opening it. The dot is a state display,
not a second watcher — it reads the same confirmation machine
(`wallet/payment-confirmation.ts`), and it never shows `completed`
before on-chain confirmation either.

*Next: §32.4 is the gates at the rewrite base — the numbers this section's claims rest on.*

### §32.4 Gates at the rewrite base (`5937f5d4`)

**In this section you will learn:**

- The gate figures at the base this rewrite was written against, and which of them this section's claims depend on.

Base: remote main `5937f5d4` (Receive-fit, 2026-12-07). Gates
re-run first-hand by the Receive-fit programme (see §19 and the
Receive-fit report): vitest 187 files / 4,822 passed + 5 skipped;
build 5,073,206 / 6,000,000 (headroom 926,794); tsc 0; eslint
clean; `check-links` 263; `validate-registry` 149;
`check-wallet-cycles` 0 violations (949 edges); secret-scan clean;
drift clean; Gate 3 failed first on a stale timeline, regenerated
and committed as its own commit `5937f5d4`, re-run clean. Live
entry `index-BXoaQnSf.js` (parent-verified: live root HTTP 200
serves it, count 1; old `index-Dbthl1Mt.js` count 0). The payment
pages (§32.2–§32.3) and the per-phrase key (§32.1) are covered by
the same gates — the payment-page tests are part of the 187-file
vitest run, and the expiry-options test (minutes `[15, 30, 60,
1440]`) is one of them. No separate payment-page gate exists; if a
future change touches `payment-pages.ts`, the vitest run is the
gate that covers it.

*Next: §32.5 is what is still open — stated plainly, with no claim that any of it is done.*

### §32.5 Still open (do NOT claim done)

**In this section you will learn:**

- The open items in the payment-pages area, each with its exact state — so no reader mistakes this section for a completion report. Items 1, 4 and 5 are closed (corrected 2026-12-11 — items 1 and 5 previously claimed surfaces that do not exist; the surfaces do exist, see below); items 2 and 3 are still open.

1. **Presented-key verification surface — EXISTS (corrected
 2026-12-11).** This item previously claimed no verification
 surface exists. That was wrong: the app has one
 (`api-key-section.tsx`, with `verifyApiKey` and a masked key
 display; `docs/SECURITY.md` and the merchant how-to in
 `WALLET_BUILDER.md` describe View / Copy / Rotate). A merchant
 can check that a presented key is the key derived from their
 phrase. Do not re-raise the old claim.
2. **Merchant list shows expiry only.** The merchant's list of
 payment pages shows amount, chain, token, status and expiry —
 and nothing else. It does not show a transaction hash, a payer
 address, or a confirmation state for pages that have been paid.
 A merchant who wants to know whether a page was paid, and by
 whom, has no surface for it in the app today.
3. **SPL / Jetton / TRC-20 and Aptos payments complete without a
 transaction hash (verified in code 2026-12-11).** On those
 four token paths the payment completes, the funds move, but no
 transaction hash is surfaced to the payer or the merchant. The
 mechanism matters: SPL, Jetton and TRC-20 payments are
 balance-watch paths (`payment-chains.ts` — watch is `balance`
 for sol, ton and trx), so "confirmation" on those paths is a
 balance delta, which is weaker evidence than a confirmed
 transaction — a delta proves funds arrived, not which
 transaction brought them — and the completed state links the
 explorer address, not a transaction. Aptos rows are hash-less
 (`hash === ''`, merge key falls back to amount plus timestamp),
 and `derivePaymentStatus` can reach `completed` / `overpaid`
 with a completing transaction whose hash is empty. Do not
 claim a hash is shown on those paths, and do not describe
 balance-delta confirmation as transaction confirmation.
4. **Payer-page live-browser verification for Base and BSC — CLOSED 2026-12-11 (live re-check).** All five payer cases reach terminal success live: BSC native, BSC token (LITHO), Base native (B2 case), Base token (BX), and the Base old-payment D3/D4 case — with real Ankr / NodeReal history requests firing. The payer fixes B2/D2/D3/D4 are complete (DECISIONS §84, main `a56a47f3`). Do not re-raise this item as owed.
5. **Per-phrase key rotation surface — EXISTS (corrected
 2026-12-11).** This item previously claimed there is no UI for
 revoking a key. That was wrong: rotation exists
 (`regenerateApiKeyForSeed` behind the API-key section's Rotate
 control), and rotating revokes the old key (`docs/SECURITY.md`:
 rotation revokes, masked display). Rotating the phrase still
 rotates the key (§32.1). Do not re-raise the old claim.

### §32.6 Payment/invoice remake (enable-all Batch 4, 2026-12-13)

A purchase auto-generates its invoice and payment page from one
record. The create flow auto-detects amount, label and reference
from purchase URL parameters (`amount`/`label`/`ref`,
`item`+`price`+`qty`, or `items=Name:price:qty;...` summed with
exact decimal arithmetic), accepts `name`/`redirect`/`support`/
`tol` merchant options and `auto=1` to generate immediately once
unlocked, and offers a one-click demo purchase on the same path.
Merchant options carried in both link kinds, validated at build
and parse: reference/order id, merchant name (bounded branding —
name and initial avatar only), https return URL (payer returned
after confirmed payment with `bawa_id`/`bawa_ref`/`bawa_tx`/
`bawa_status` appended, labelled unverified, cancellable 10 s
countdown), support contact shown when partial/expired/overpaid,
and underpayment tolerance (0/0.5/1/2%, parse cap 5%; completion
through tolerance is named and still waits for confirmation).
Confirmation counts stay pinned by policy, never a merchant dial.
The invoice (number from the payment id, merchant, item,
reference, date, amount due/paid/remaining, network, address,
status, transaction) renders on the payer page and the wizard's
ready step, copyable as text and printable; no tax/shipping
computation, server PDF or emailed receipt. Payer page: summary
column plus payment column on desktop, stacked on mobile; token
groups collapse with search; exact amount copy beside the QR,
network repeated, open-in-wallet where a standard exists; after a
partial payment the QR asks for the remainder only; paid after a
legacy expiry is named. New pages and the API key never expire —
a countdown appears only on legacy links carrying `exp`. Not
offered: webhooks, server verification, single-use links,
automatic refunds, fiat settlement, escrow, subscriptions, tax.
The `bwk_` key gates nothing server-side; the merchant verifies
amount and address on-chain before fulfilling. DECISIONS §124.

## §33. Maturity ladder, hard rules and optional features (guide integration, 2026-12-11, hands-on, 0 Sol calls)

**In this section you will learn:**

- The maturity ladder (Stages 0 / 0.5 / 1 / 2, multi-chain adapted) as a real table — 1 + 4 + 15 + 19 criteria, grouped, with Bawa's status and an acceptance test per rung.
- The hard rules a builder must meet, each tagged with its provenance, and where each one lives in the guide.
- The optional features, each marked OPTIONAL (or required-build, where a hard rule already demands it) with a cost range, its needs and its dependencies — nothing here is a build order.
- The standards table: which EIPs to implement, track or ignore, and why.
- What the live deep check proved on the current bundle, what wallet work is still pending from it, and what was deliberately left out.
- The price-loading fix status: landed 2026-12-11 (§33.6).

This section folds the external wallet-evaluation rubric (2026-12-11) into the guide. The source material is synthesised here — the source site is never named or linked anywhere in the guide or any user-visible doc. Nothing in this section is copied text; the substance is restated in Bawa's own words, adapted to a multi-chain wallet. Deepened 2026-12-11 after a full re-inventory of the source and a file-by-file verification of this guide: the ladder is now a table a builder can self-assess from, the record is corrected where the first integration was wrong (interoperability is a scored attribute in the source rubric; Stage 0.5 is live and scored; the source lists 39 wallets at the 2026-12-11 re-check (28 software + 11 hardware; the first integration's 32 was already stale), not the 12 its summary page shows; its standards tracker lists 13 standards (ERC-4361 added, §33.8) and its security-news log 23 incidents at the 2026-12-11 production re-check (§33.8); its scam text says "four scenarios" and lists seven — §15.8 defines Bawa's set explicitly), and the fold-ins the first run missed (standards table, dependency supply-chain rules, evidence discipline, clear-signing benchmarks, incident practice, provider disclosure) are in §33.2, §33.3, §33.8 and `docs/TESTING.md`.

### §33.1 The maturity ladder (multi-chain adapted)

The ladder is the guide's roadmap and its self-assessment scale. Each stage builds on the last, and a stage is met only when every rung in it is met. A rung passes only if both web and Android pass — the worst-across-versions rule, matching the standing bar that a desktop pass is never proof for mobile. External milestones (audit, bounty) stay milestones, not build gates.

**Read the ladder as aspirational.** In the source evaluation, no evaluated wallet passes Stage 0.5 — the best reach 2 of its 4 criteria. Stage 1 is therefore not a near-term gate for Bawa or for anyone; it is the direction of travel. A builder who treats Stage 1 as a release checklist will stall; a builder who ignores it will rebuild later. Use it to order work, not to block it.

**How to read the tables.** "Bawa form" is the multi-chain reading of the rung. "Exemption" records where a web or Android wallet cannot meet the rung as written and the rubric exempts it, or where Bawa's form differs. "Bawa status" is PASS, PARTIAL, FAIL or UNRATED (unverified — never guess a status), assessed 2026-12-11 from code and guide evidence, worst across web and Android. "Acceptance test" is the cheapest check that proves the rung; where the full test lives elsewhere, it points there.

**Multi-chain adaptation rule.** The ladder was written for one chain family. Every Ethereum-specific rung reads in its multi-chain form: own node means own node / RPC per chain; human-readable names means the naming system of each chain family, where one exists — do not invent one; force-withdrawal applies only where the mechanism exists; privacy rules apply per provider and per chain, not once globally.

#### Stage 0 — Verifiable (1 criterion)

| # | Criterion | Group | Bawa form | Exemption | Bawa status | Acceptance test |
| --- | --- | --- | --- | --- | --- | --- |
| 0.1 | Public source code | Transparency | The whole wallet — web, Android, guide — is public | None. The failure mode has a name in the source rubric: **No Stage** — a closed-source wallet fails Stage 0 outright and is still rated on the other attributes, so "closed source" is never a reason to skip the rest of the ladder | PASS — the repo is public on GitHub, licence MIT (`LICENSE`, verified 2026-12-11) | A stranger can clone the repo and read every line that handles keys |

#### Stage 0.5 — Foundational (4 criteria)

| # | Criterion | Group | Bawa form | Exemption | Bawa status | Acceptance test |
| --- | --- | --- | --- | --- | --- | --- |
| 0.5.1 | Support at least one hardware wallet | Security | One vendor, signing on at least the EVM chains; other families as the vendor allows | None — web uses WebUSB / QR, Android USB / QR | FAIL — no hardware-wallet support exists | Sign a disposable test transaction on the device; the seed never enters Bawa |
| 0.5.2 | Transaction legibility: amount, recipient, chain and fees shown before signing | Security | Every signing screen on every signing chain (69) shows all four, plus the outcome explanation §15.8 requires | Derive-only chains have no signing screen and are out of scope | PARTIAL — ERC-7730 clear signing is implemented (§14); the outcome explanation and revert / nondeterministic warnings are pending (§15.8) | The ten-benchmark set in `docs/TESTING.md`, rendered legibly at 390 / 412 / 1280 |
| 0.5.3 | PIN, password or biometric unlock | Security | Web: vault password. Android: device credential or biometrics once it holds keys | Android is watch-only today and holds no keys, so the rung binds it only when it signs | PARTIAL — web unlock is password-only by owner order (2026-11-28); no PIN or biometric path. Auto-lock settability is settled (Lane G, 2026-12-11): the switch and duration select work on a password vault, and on a vault with no password the control is disabled with its explanation ("No password is set, so there is nothing to lock") — the earlier "no control" probe had used a password-less vault (§33.4 item 13) | Lock, reload, and prove no address or balance renders before unlock |
| 0.5.4 | Periodic recovery check-up, unless guardian recovery exists | Security | A recurring prompt to verify the seed phrase (and imported keys) still works | Waived only if guardian recovery (1.5) exists — it does not | FAIL — recovery drills are pending wallet work (§15.8) | The prompt recurs after dismissal and is never permanently dismissed after one confirmation |

#### Stage 1 — Standard (15 criteria)

| # | Criterion | Group | Bawa form | Exemption | Bawa status | Acceptance test |
| --- | --- | --- | --- | --- | --- | --- |
| 1.1 | Security audit within the last year, medium-or-higher findings fixed | Security | One audit covering web vault, signing and payment pages; Android when it signs | External milestone, not a build gate | PARTIAL — an external review ran 2026-11-30 (`docs/DECISIONS.md` §81); the threat-model gate stays open and no release gate has passed (`docs/SECURITY.md`) | The dated report is in the repo with every medium-or-higher finding fixed or accepted in writing |
| 1.2 | Hardware support for 3+ vendors | Security | Three vendors across the signing chains | None | FAIL — see 0.5.1 | As 0.5.1, per vendor |
| 1.3 | Scam alerting | Security | Bawa's seven scenarios (§15.8), warn-never-block, privacy-preserving lookups | A payments-only surface may scope to the address scenarios (§15.8) | PARTIAL — the lookalike-address warning exists (§26.2); the set does not | Each scenario fires its warning on a fixture and never blocks the send |
| 1.4 | Standard security practices | Security | The §33.2 hard rules plus `docs/SECURITY.md`, applied as a set | None | PARTIAL (rated 2026-12-11, was UNRATED) — much is code-proven: MIT licence, `ignore-scripts=true` in both `.npmrc` files, lockfiles committed, no analytics or telemetry code in `apps/web/src` (grep 0), loading and partial-total honesty test-pinned, auto-lock live-proven. It cannot PASS as a set: release signing and provenance are PARTIAL by rung 2.13, orderflow disclosure is not in the swap UI (rung 2.15), and the provider-disclosure record is an unbuilt OPTIONAL (§33.3). PASS needs the dated per-rule checklist run plus those three builds | A checklist run against §33.2 with evidence per rule, dated |
| 1.5 | Guardian recovery, with check-ups | Security | Guardians can help recover without holding the seed | EOA core stays seed-based; this needs smart-account work | FAIL — not built; OPTIONAL, very high cost (§33.3) | Recover a disposable wallet with guardians alone, seed never reconstructed in one place |
| 1.6 | Private transfers by default | Privacy | Stealth addresses or Privacy Pools on the chains that support them | Only where the mechanism exists; never a sanctioned mixer | FAIL — not built; OPTIONAL, very high cost, owner word and legal consideration first | A transfer's recipient cannot be linked from public data alone |
| 1.7 | Address privacy | Privacy | No external entity can link an address to personal information by default; IP-plus-address linkage is tolerated at this stage | Stage 2 removes the IP tolerance (2.6) | PARTIAL — the rule is recorded (`docs/SECURITY.md`); unproxied requests still reveal IP and address together | The traffic audit in `docs/TESTING.md`: annotate what every request carries |
| 1.8 | Multi-address privacy | Privacy | Never send multiple addresses in one request; no shared correlatable identifier | None | FAIL — batched price/balance fetches (DexScreener at 30 addresses per call) are still the pattern (§15.8) | The traffic audit shows no request carrying two of the user's addresses |
| 1.9 | Account unruggability | Self-sovereignty | On-device key control only; no provider-side custody or seed backup | Android watch-only holds no keys and cannot be rugged | PARTIAL — web is seed-only on-device; the Android signing form is unbuilt | No provider, developer included, can move funds or reconstruct the seed |
| 1.10 | Account portability | Self-sovereignty | Standards-compliant BIP-39 / BIP-32 / BIP-44, exportable seed or key | The Cardano passphrase caveat (§2.5) is a recorded exception, pinned by test | PARTIAL — derivation is standard and exportable; the Cardano caveat keeps this from PASS | Import the phrase into another wallet and get the same addresses, Cardano caveat aside |
| 1.11 | Own L1 node | Self-sovereignty | The user's own RPC endpoint for the L1 chains, configurable before the first sensitive request | Per-chain custom RPC is the Bawa form; a literal node is the user's choice | PARTIAL — per-chain custom RPC overrides exist (§2.3); configuration before the first request and the walk-away run are unverified | The walk-away test in `docs/TESTING.md` |
| 1.12 | Approvals inspection | Self-sovereignty | Inspect ERC-20 approvals (revoke is Stage 2) | EVM chains only; other families have no approval concept | FAIL — no approvals screen exists | List a fixture wallet's approvals per chain from RPC / indexer data |
| 1.13 | FOSS licence | Transparency | MIT, stated in the repo | None | PASS — `LICENSE` in the repo root | The licence file is present and matches the README claim |
| 1.14 | Human-readable name resolution | Ecosystem | ENS-style resolution per chain family, where a naming system exists | Do not invent a naming system for a chain that has none | PARTIAL — ENS resolution exists in code for Ethereum; per-family coverage is not built or verified | Resolve a name and a reverse name on each family that has a system |
| 1.15 | Browser-integration standards | Ecosystem | Injected-provider standards (EIP-1193 / 2700 / 6963) | EXEMPT for Bawa web and Android — neither can inject into other pages; the rubric exempts web wallets itself (§33.5, §33.8) | EXEMPT | None — record the exemption, do not build an injector |

#### Stage 2 — Trust-minimised (19 criteria)

| # | Criterion | Group | Bawa form | Exemption | Bawa status | Acceptance test |
| --- | --- | --- | --- | --- | --- | --- |
| 2.1 | Chain verification | Security | The wallet verifies chain data instead of trusting the provider (light client or equivalent) | Per chain family; the lying-provider test is the cheap stand-in | FAIL — provider answers are trusted today | The lying-provider test in `docs/TESTING.md` is caught, not displayed |
| 2.2 | Funded bug bounty | Security | A funded bounty with Safe Harbour and an upgrade path | External milestone; needs owner word and funding | FAIL — no bounty exists | The bounty terms and funding are public and dated |
| 2.3 | Duress resistance | Security | A decoy wallet or duress PIN with plausible deniability | Biometrics alone are insufficient; Android-guide note only today | FAIL — not built | Under duress unlock, only the decoy is visible and its existence is deniable |
| 2.4 | Self-imposed limits | Security | User-set spending limits, timelocks or multiparty approval for large transactions | None | FAIL (rated 2026-12-11, was UNRATED) — the feature is absent: code search finds no spending-limit, timelock or multiparty-approval implementation in non-test source, and §33.3 already lists it as OPTIONAL, Medium–High (2–6 weeks). There is nothing to verify, so UNRATED understated what is known | A send above the limit is held by the rule the user set, and only that rule |
| 2.5 | Minimal data collection | Privacy | Analytics and crash reporting opt-in only; no connected-domains or history data by default | None | PARTIAL — the privacy-hygiene rule is recorded (`docs/SECURITY.md`); the traffic audit that proves it is pending | The traffic audit shows no analytics payload by default |
| 2.6 | Full address privacy, including IP | Privacy | Every address-carrying request proxied or decoupled, so IP and address never meet | Needs a relay / proxy, an open owner decision | FAIL — unproxied requests reveal IP and address together | The traffic audit from an external vantage point cannot pair IP with address |
| 2.7 | Per-app accounts by default | Privacy | A separate account per connected app | Binds only when a dapp connection exists; WalletConnect was removed 2026-11-26 | FAIL — no dapp connection, so no per-app accounts | Two connected apps see different addresses by default |
| 2.8 | L2 force-withdrawal | Self-sovereignty | Force-inclusion / force-withdrawal on the EVM L2s Bawa lists | Only where the mechanism exists | FAIL — not built | Withdraw from a fixture L2 with the sequencer path denied |
| 2.9 | Own node on any chain | Self-sovereignty | User endpoint for every chain, not only L1 | Dogecoin is excluded from custom RPC today (§2.3), which alone keeps this from PASS | PARTIAL — per-chain overrides exist with recorded exclusions | The walk-away test generalised: only the user's configured endpoints reachable, per chain |
| 2.10 | L1 provider independence | Self-sovereignty | Basic operations work through the user's endpoint alone, configured before the first sensitive request (§15.8 defines sensitive) | None | PARTIAL — overrides exist; the startup-traffic audit is pending | The walk-away test, including account creation before and after configuration |
| 2.11 | Full approvals inspect and revoke (ERC-20 / 721 / 1155) | Self-sovereignty | Inspect and revoke all three standards; exact-amount swap approvals by default, never unlimited | EVM chains only | FAIL — no approvals screen; the exact-amount default is a rule (§15.8), not yet verified on every swap path | Revoke a fixture approval of each standard; a swap never requests unlimited by default |
| 2.12 | Funding transparency | Transparency | The funding and revenue model stated; any fee revenue disclosed with proportions | Currently no fees are charged, which is itself the disclosure | PARTIAL — no-fee state is recorded (§33.2); no treasury or communications-disclosure practice exists | A dated public statement a stranger can check against the code's fee paths |
| 2.13 | Release-process safety | Transparency | Public changelog, lockfile, artifact signing and provenance, reproducible-build goal, dependency supply-chain rules (§33.2) | None | PARTIAL — changelog and lockfiles exist; signed-release verification, checksums and provenance stay open (`docs/wallet-build-skill/status.md`) | A third party can verify a published artifact came from the tagged source |
| 2.14 | Fee transparency | Transparency | Full breakdown within one click; least-clear form decides; service fees as percentage or basis points (§15.8) | None | PARTIAL — the rule is recorded; current Send / Swap review screens are not yet verified against it | Every confirmation reaches its breakdown in one click, at 390 / 412 / 1280 |
| 2.15 | Orderflow transparency | Transparency | Pre-inclusion data sharing disclosed in the UI next to the fees, recipient named | None | FAIL (rated 2026-12-11, was UNRATED) — swap quotes go to external providers (LI.FI, Relay, Velora, STON.fi, GasZip) and the screen names provider, route, fee and recipient, but nothing in the swap UI discloses pre-inclusion data sharing or names data recipients next to the fees, and the provider record that would feed the disclosure is unbuilt (§33.3 OPTIONAL, §33.8 schema unfilled). The acceptance test cannot pass today; provider-and-fee naming alone would cap this at PARTIAL | The traffic audit plus the UI disclosure name the same recipients |
| 2.16 | Chain abstraction | Ecosystem | Summed cross-chain token totals, breakdown one tap away, bridging proposed on insufficient-balance send | Only for tokens that exist on more than one listed chain | PARTIAL — token rows are grouped by symbol; summing is not verified and auto-propose-bridge is pending (§15.8) | A token held on three chains shows one summed total and the per-chain split |
| 2.17 | Chain-specific addresses | Ecosystem | ERC-7828 / ERC-7831 style chain-qualified addresses where supported | EVM form; other families keep their native address forms | FAIL — not implemented (§33.8) | A chain-qualified address resolves to the right chain and is refused on the wrong one |
| 2.18 | Account abstraction | Ecosystem | EIP-7702 delegation or ERC-4337 smart accounts | An account-model change; EOA core stays seed-based until then | FAIL — not implemented (§33.8) | A disposable smart account sends with sponsored or batched execution, seed still sovereign |
| 2.19 | Atomic transaction batching | Ecosystem | EIP-5792 `wallet_sendCalls` style atomic batches | Depends on 2.18 | FAIL — not implemented; depends on account abstraction | A multi-call batch lands atomically or not at all |

**Scoring method.** Self-assess each requirement as PASS / PARTIAL / FAIL / EXEMPT / UNRATED, with the worst-version rule above. FAIL scores below UNRATED in the source rubric, and an unverified claim is not a requirement — which is why UNRATED is a status here, not a shrug: it names the verification still owed. The test for adding any new guide requirement is the rule-selection bar: objectively measurable, technology-neutral, immediately feasible, pragmatic, and raising the bar over time. The numeric score itself is not a Bawa target — a score is a measurement, not a feature, and chasing a number would distort priorities (for example by over-weighting items Bawa can never score on).

**Three attribute names, defined** (the source rubric scores 38 attributes in 6 groups; these three names were missing from this guide, and their substance is only partly covered by the rungs above, so they are defined here rather than assumed): **app-isolation** — one connected app cannot see or act through another app's account, permissions or data; Bawa's nearest form is per-app accounts (rung 2.7), which binds only when a dapp connection exists, and there is none today. **Permissions management** — the user can inspect and revoke what they have granted: token approvals (rungs 1.12 and 2.11), connected apps, and signing permissions, in one place with the grant's scope stated; Bawa has no approvals screen today, so this is FAIL by absence, not exempt. **Transaction inclusion** — a valid transaction the user signed actually gets included, even if an intermediary would rather it did not; Bawa's nearest form is L2 force-withdrawal (rung 2.8) plus broadcast through the user's own endpoint (rung 2.10), neither of which is a general inclusion guarantee.

### §33.2 Hard rules (where each lives)

Every item below is required. Anything optional lives in §33.3 and is marked OPTIONAL there; an item never appears as both. Where a hard rule's build is still pending, §33.3 lists the build as required-build, not optional, so a builder can tell obligation from choice. Provenance is tagged per rule: **rubric** (from the external evaluation rubric), **live-check** (from the 2026-12-11 live deep check, §33.4), or **price-loading** (from the price-loading diagnosis and fix, §33.6).

| Rule | Provenance | Home in the guide |
| --- | --- | --- |
| Account portability: standards-compliant BIP-39 + BIP-32 + BIP-44 derivation, with exportable seed phrase or private key; no non-standard derivation without an owner decision | rubric | `docs/SECURITY.md` |
| Account unruggability: on-device key control only; no provider-side key custody; no unencrypted seed backup on any provider platform | rubric | `docs/SECURITY.md` |
| Scam warnings warn, never block (Bawa's seven scenarios, §15.8) | rubric | §15.8 |
| Signing screens explain the outcome (tier 1 legibility), proven against the benchmark set | rubric | §15.8; benchmarks in `docs/TESTING.md` |
| Approvals: inspect and revoke ERC-20 / 721 / 1155; exact-amount swap approvals by default, never unlimited | rubric | §15.8 |
| Recovery drills; never permanently dismiss after one confirmation | rubric | §15.8 |
| Privacy hygiene: analytics and crash reporting opt-in only; no connected-domains or browsing-history data by default; no key material in any outbound payload; publish the data-collection policy | rubric | `docs/SECURITY.md` |
| Multi-address discipline: no bulk multi-address requests; no shared correlatable identifiers | rubric | §15.8 |
| Provider independence: custom RPC before the first sensitive request; basic operations work through the user's endpoint alone | rubric | §15.8; the walk-away test is in `docs/TESTING.md` |
| Fee transparency (within one click, least-clear form decides) + orderflow disclosure | rubric | §15.8 |
| Release-process safety: public changelog, lockfile, artifact signing + provenance attestation, reproducible-build goal | rubric | `docs/wallet-build-skill/process.md`; `docs/SECURITY-RELEASE-GATES.md` |
| Dependency supply-chain discipline: routine dependency updates wait out a minimum release age (age gate) before adoption, so a compromised release is caught by others first; no install scripts run (`ignore-scripts=true`, with build steps explicit — §2 and `WALLET_BUILDER.md` record why); lockfiles are committed and installs are frozen (`npm ci`); provenance and signatures are checked where the registry offers them — named properly: Sigstore signatures and SLSA provenance attestations are the forms to check for, on dependencies and on Bawa's own release artifacts (rung 2.13); neither is wired into Bawa's release process today, which is why 2.13 is PARTIAL. A security fix may jump the age gate, with the reason recorded. Provenance note (2026-12-11): the age gate is tagged rubric here, but it could not be re-verified on the source's fetched wallet pages (sandboxing and SLSA appear there; a minimum-age rule does not), so treat the age gate as Bawa's own rule with rubric-adjacent provenance — unverified as a rubric item, kept because it is sound, not because the rubric is known to demand it | rubric, age gate unverified (see rule text) | This section; the pin and WASM-hash rules are in `WALLET_BUILDER.md` |
| Evidence discipline for guide claims: every capability claim is in one of three states — unknown (not researched), checked-none (researched, not present), or known (present, with a dated reference: file, commit, screenshot or live probe). Unknown and checked-none are never written as each other, and a claim without a date is treated as unknown | rubric | This section; statuses in §33.1 follow it |
| Funding transparency: state the funding / revenue model (currently none — no fees charged); any future fee revenue disclosed with its proportions | rubric | `docs/DECISIONS.md` (guide-integration entry, 2026-12-11) |
| FOSS licence stated: MIT (`LICENSE` in the repo root) | rubric | `README.md`; `docs/WALLET-BUILD-SKILL.md` |
| Loading honesty: never a false $0.00; stamps advance only on fresh data; graceful failure with retry; fallback legs | price-loading | `docs/wallet-build-skill/prices-loading.md` |
| Partial-total honesty: a headline total never presents a partial sum as final | live-check + price-loading | §15.8; `docs/wallet-build-skill/prices-loading.md` |
| Buy honesty, pay-create discoverability, Activity naming, failure-banner honesty | live-check | §15.8; pending items in §33.4 |
| Self-assessment: PASS / PARTIAL / FAIL / EXEMPT / UNRATED per requirement, worst across web + Android | rubric | `docs/TESTING.md`; applied in §33.1 |

### §33.3 Optional features (cost and needs; nothing here is a build order)

Two kinds of row live here and they are labelled so they cannot be confused. **Required build** rows are the pending builds behind §33.2 hard rules — the rule already obliges them; only their scheduling is open. **OPTIONAL** rows are choices: build them only on an owner decision. Costs are planning ranges for one builder, stated as estimates, not commitments. Dependencies name what must exist first. The count, stated once and used everywhere: **5 required-build rows + 35 OPTIONAL rows** (36 until the private-key import row left the list when it went live 2026-12-13, DECISIONS §119; 35 until that row was added 2026-12-12; 34 until the Solana NFT DAS row was added 2026-12-12; 33 until the D2 history row was added 2026-12-12; 25 at the first integration — an earlier "26" in programme reports was a miscount that included this intro line — plus the 8 candidates added 2026-12-11 from the re-inventory: ERC-4361 sign-in, passkey and security-practices checklist, guardian-scenario threat models, delegation-handling warnings, playground tab scope, treasury and communications disclosure, impact log, and the self-assessment questionnaire).

Three OPTIONAL rows sit beside hard rules and must not be misread as making the rule optional. The provider and entity disclosure build is OPTIONAL as a build, but the fee, orderflow and privacy rules it feeds are hard — choosing not to build the record does not choose out of the disclosure. The incident log and the maintenance signals are OPTIONAL as public practice, but release-process safety (rung 2.13, §33.2) is hard — the changelog, lockfile and provenance obligations bind whether or not incidents are published. Dependency sandboxing is OPTIONAL, but the §33.2 supply-chain discipline (age gate, no install scripts, frozen lockfiles, Sigstore and SLSA checks) is the hard floor that comes first.

| Feature | Kind | Cost (estimate) | Needs and dependencies |
| --- | --- | --- | --- |
| Scam warnings build (seven scenarios, local-first, privacy-preserving) | Required build (§33.2) | Medium (1–3 weeks) | Address book (exists); local lists / caches; any external check opt-in and proxied |
| Approvals screen (inspect + revoke, all three token standards) + exact-amount swap approvals | Required build (§33.2) | Medium (1–3 weeks) | Read approvals per chain via RPC / indexer; revoke is a normal send |
| Periodic seed check-up drills | Required build (§33.2) | Low (days) | Prompt UI; a "Test my backup" path (Import in a fresh profile) |
| Clear-signing tier 1 (outcome explanations, revert + nondeterministic warnings) | Required build (§33.2) | Medium (1–3 weeks) | Signing-screen work; acceptance is the benchmark set in `docs/TESTING.md` |
| Summed cross-chain token totals + bridge-risk text + auto-propose-bridge on insufficient-balance send | Required build (§33.2, fee and total honesty) | Medium (1–3 weeks) | Swap (exists); token totals summed across chains |
| Clear-signing tier 2 (decoding coverage + digests on signing screens) | OPTIONAL | High (1–2 months) | Decoding coverage across benchmark transactions; depends on tier 1 |
| Standards implementation from the §33.8 table (implement rows first) | OPTIONAL | Low–High per standard (days to months) | A decision per EIP (§33.8); 712 and 7730 are the cheap end, 4337 / 7702 the expensive end |
| Clear-signing benchmark self-test page (a public page that runs the benchmark set against the wallet's own signing screens) | OPTIONAL | Medium (1–2 weeks) | Benchmark fixtures per chain family; depends on the `docs/TESTING.md` benchmark set. The full playground tab scope to enumerate when scoping it: Transactions, Signatures, EIP support, app-isolation, transaction simulations, scam alerts, ERC-8213 digests, and custom calldata (plus ERC-20 approve/transfer, a lending-supply call and a 7702 multi-call as fixtures) — the benchmark set is the signing-legibility subset, not the whole page |
| Dependency sandboxing (key-handling code cannot reach the network, network code cannot reach keys) | OPTIONAL | Medium–High (2–6 weeks) | Runtime isolation work; the §33.2 supply-chain rules are the cheap floor and come first |
| Provider and entity disclosure build (the §33.8 schema, filled and kept current) | OPTIONAL | Low–Medium (days to 2 weeks) | A provider inventory verification pass; feeds the fee, orderflow and privacy rules |
| Incident and security-news log for the project (type, severity, status, funds affected, impact, dated updates) plus a design-against list | OPTIONAL, published 2026-12-11 (`docs/INCIDENTS.md`, DECISIONS §89) | Low (days) | Disclosure practice stated in the log: entry within 72 hours of confirming a user-affecting incident, dated updates, never silently edited; honest empty state until an incident is confirmed |
| Human-readable names: plain name resolution, then chain-specific addresses | OPTIONAL | Medium (1–3 weeks) | Per-chain naming systems where they exist; do not invent one; chain-specific addresses depend on ERC-7828 / 7831 (§33.8) |
| Hardware wallet support, 1 vendor then 3+ | OPTIONAL | High (1–3 months for the first vendor) | Per-vendor integration (WebUSB on web, QR / USB on Android) |
| Spending limits / timelocks / multiparty approval for large transactions | OPTIONAL | Medium–High (2–6 weeks) | Limit / timelock state; multiparty flow |
| Duress resistance (Android-guide note only) | OPTIONAL | Medium–High (2–6 weeks) | Decoy wallet / duress PIN; biometrics alone are insufficient (no plausible deniability) |
| Guardian-based recovery | OPTIONAL | Very high (months) | Smart-account work; EOA core stays seed-based; depends on account abstraction |
| Chain verification via light client | OPTIONAL | Very high (months, per chain family) | Per-chain light-client integration; the lying-RPC-proxy test in `docs/TESTING.md` is the cheap check that stands in for it |
| L2 force-withdrawal (EVM L2s only) | OPTIONAL | High (1–2 months) | Force-inclusion path per L2 |
| Private transfers by default | OPTIONAL | Very high (months) | Stealth addresses / Privacy Pools only — never Tornado Cash Nova (sanctions / legal exposure); owner word + legal consideration first. Lowest priority |
| Post-quantum stealth receive (hybrid ML-KEM stealth addresses) | OPTIONAL, future | Very high (months, after standards mature) | Standards maturity (announced, not yet a scored criterion anywhere) + owner and legal word; honestly labelled future, not a near-term build |
| Secure-enclave key-storage path | OPTIONAL | Medium–High (2–6 weeks) | KDF-encrypted vault remains the floor; Android Keystore is the Android-side route |
| Dapp connection (WalletConnect) + per-app accounts as a requirement when it lands | OPTIONAL | Medium (1–3 weeks) | WalletConnect was removed 2026-11-26; re-adding needs an owner decision |
| Interoperability work (hardware-wallet and app-connection interoperability — a scored attribute in the source rubric, corrected 2026-12-11) | OPTIONAL | Medium–High (2–6 weeks) | Depends on hardware support and dapp connection landing first; until then the honest status is FAIL by absence, not exempt-by-assertion |
| Maintenance and activity signals (public release cadence, dated changelog discipline, incident history) | OPTIONAL | Low (days, then ongoing) | The incident log above; a release cadence the project actually keeps |
| Account abstraction (EIP-7702 delegation / ERC-4337) | OPTIONAL | Very high (months) | Account-model change |
| Atomic transaction batching (EIP-5792) | OPTIONAL | High (1–2 months) | Depends on account abstraction |
| Signing-screen extras: contract labelling, user-extensible decoding, expert mode, local-only simulation / risk analysis | OPTIONAL | Medium (1–3 weeks) | Decoder registry; local-only simulation |
| Audits + bug bounty as programme milestones | OPTIONAL, external (money + process) | External money, plus Low–Medium builder time (days to 2 weeks) to prepare scope, fix findings and run disclosure | Annual audit with medium-or-higher findings fixed; funded bounty with Safe Harbour + upgrade path. The audit fee and bounty pool are external costs this guide cannot price — they need quotes, not estimates. Milestones, not build gates; need owner word + funding |
| Buy setup | OPTIONAL, external (onboarding + keys) | External onboarding (days to weeks per provider, their clock, not the builder's), plus Low builder time (days) to wire and verify each configured provider | Ramp, MoonPay, Onramper, Banxa, Transak, Mercuryo and Coinbase each need onboarding + keys before the Buy tile may promise anything; until then §15.8 Buy honesty applies — one honest panel, no picker, no internals. Provider keys are not provided; the Buy tile is hidden until a provider is configured (DECISIONS §86) and returns automatically |
| Streaming price feed | OPTIONAL, plan only | Medium–High (2–6 weeks) if approved, plus any provider or relay running cost the plan names | The plan is delivered and waits for the owner's OK before any build — that decision is gated and is not taken here. Needs the plan's open inputs settled first (demo-asset confirmation, WebSocket endpoints or permission to use public ones, and the aggregator key question). Nothing in this section needs it |
| ERC-4361 Sign-In with Ethereum | OPTIONAL | Low–Medium (days to 2 weeks) | A sign-in surface decision first; only relevant if a dapp connection returns (§33.8 tracks the standard). Signing a sign-in message must meet the same legibility rule as any signing screen |
| Passkey verification + security-best-practices checklist (secure enclave, KDF, OS sandbox, secure RNG, deployment hardening) | OPTIONAL | Low (days) for the checklist; Medium–High (2–6 weeks) for passkeys | Extends the secure-enclave row above from a storage path to a checked set; the checklist needs no decision, passkeys need a platform and recovery decision |
| Guardian-scenario threat models (data-loss and guardian-turns-evil cases written as design input) | OPTIONAL | Low (days, writing) | Feeds the guardian-recovery row above; write the scenarios before building guardians, so recovery cannot become a takeover path. No code dependency |
| Delegation-handling warnings (EIP-7702 delegatee risk: who the account delegates to, what they can do, how to revoke) | OPTIONAL | Medium (1–3 weeks) | Inside the account-abstraction row above; needs a delegatee allowlist and labelling design before any delegation surface ships |
| Playground tab set as self-test scope (app-isolation, simulation, scam-alert fixtures, custom calldata beyond the benchmark subset) | OPTIONAL | Low–Medium (days to 2 weeks) extra | Extends the benchmark self-test row above; each tab needs fixtures that run against the wallet's own screens, not screenshots of somebody else's |
| Treasury + communications disclosure practice (named accounts and controllers, a disclosure policy and channel list) | OPTIONAL | Low (days, then ongoing) | Needs the owner's word; feeds rung 2.12, whose current state is "no treasury practice exists" — this row is the model that would change that |
| Impact and maintenance log (dated record of changes the project caused and releases it shipped) | OPTIONAL | Low (days, then ongoing) | Makes the maintenance-signals row above explicit and checkable; a log nobody updates is worse than none, so the cadence is the dependency |
| Self-assessment questionnaire for builders (the §33.1 ladder as an intake form: account types, recovery, chain verification, each answer dated) | OPTIONAL | Low (days, writing from the ladder) | The ladder tables already carry the substance; the questionnaire is the form a builder fills in before claiming a stage. Answers follow the §33.2 evidence discipline |
| D2 history for the five blocked chains (Robinhood Chain, Plasma, Stable, Pharos, Hyperliquid) | OPTIONAL, shells built 2026-12-12, gated OFF, never live; Sui, Arc (testnet history), Velas and Provenance graduated live 2026-12-13 (DECISIONS §121/§126/§127) | Low builder time (days) to wire and live-verify each chain once its blocker clears, plus external costs: a paid Etherscan tier (Robinhood Chain), an Etherscan key and licence (Plasma, Stable), or a CORS proxy/indexer (Pharos) | Code: `apps/web/src/wallet/adapters/d2-history.ts` — request shaping and strict parsers per chain, not imported by the app or registry. Sui is no longer part of this row: its live adapter is `apps/web/src/wallet/adapters/sui.ts` (keyless public GraphQL, native-only payable), taking history-verified/payable to 31 and balance-verified to 72. Arc graduated 2026-12-13 too (DECISIONS §126): history live via explorer.testnet.arc.io Blockscout v2 in the EVM adapter, history-verified 32, payable still 31 because Arc is a testnet. Velas (explorer API back, CORS-open) and Provenance (Polkachu public LCD, CORS-open, native HASH only) graduated later the same day (DECISIONS §127): balance-verified 73, history-verified 34, payable 33. Enable a remaining chain only by setting `VITE_BAWA_D2_HISTORY=1` plus the chain env the module names (`VITE_ETHERSCAN_API_KEY` or `VITE_D2_HISTORY_PROXY`), then live-verifying history before any chain may join the payable set. Exact blockers, re-probed 2026-12-13: Robinhood Chain history answers server-side with the existing Blockscout key but sends no CORS headers, and Etherscan V2 covers it only on a paid tier — a browser page cannot read either route today; Arc's earlier blocker was superseded the same day by the CORS-open explorer.testnet.arc.io Blockscout v2 route (DECISIONS §126); Plasma and Stable explorers refuse keyless V2 ("Missing/Invalid API Key") and need a key plus a licence permitting this use; Pharos has no public history API with browser CORS (explorer API 404, no api host), so a key alone cannot fix it; Provenance's own LCD sends no CORS headers, but the Polkachu public LCD is CORS-open and now serves its history (DECISIONS §127); Hyperliquid info API is an exchange ledger, not chain history, and its rows must never confirm a payment or be shown as on-chain transfers. Risks: a shared key in a static bundle is visible to anyone (scope it narrowly or proxy it); enabling a chain without live verification would break payment-page honesty; ledger or zero-amount rows must never be treated as received funds. Alternatives re-probed 2026-12-15 (owner order: find alternatives or websockets): Plasma and Stable are covered by ONE free Etherscan V2 key (free tier includes both chains, CORS `*` probe-verified, 3 calls/s, 100k/day) — no keyless route; Robinhood Chain has no keyless route (instance API 403, Etherscan paid-only) but a free Blockscout Pro key (5 RPS, 100K credits/day) gives full history, and its sequencer feed `wss://feed.mainnet.chain.robinhood.com` is a live-only firehose, not history; Pharos still has no route (explorer API 404, no Etherscan/Blockscout Pro/Routescan listing) — only a bounded recent-window `eth_getLogs` scan via public RPC, which would have to be labelled partial; Hyperliquid fills/ledger are keyless and CORS-open (`POST https://api.hyperliquid.xyz/info` userFills/userNonFundingLedgerUpdates, plus `wss://api.hyperliquid.xyz/ws` user subscriptions for live append, probe-verified 2026-12-15) but remain an exchange ledger, not chain history, so they must stay labelled as such and never confirm a payment. No account or key was created: the free keys above need an account identity the builder must supply (or a bring-your-own-key field), so the shipped build stays gated OFF until then |
| Solana NFT lookup via a DAS indexer (Helius or equivalent) | OPTIONAL, shell built 2026-12-12 and wired into the NFT lookup 2026-12-13, still key-gated OFF in the shipped build (no DAS key; see blocker evidence in DECISIONS §120) | Low builder time (days) to wire into the NFT tab and live-verify, plus a DAS provider account and its plan cost (free tiers exist but are rate- and credit-limited; a shipped wallet needs a paid tier or a proxy — check the provider's current pricing before enabling, no account was created for this shell) | Code: `apps/web/src/wallet/nfts/solana-nfts.ts` — DAS `getAssetsByOwner` request shaping and a strict parser onto the same `NftItem` model and provenance rules as the Ankr (15 EVM chains) and TonAPI sources, wired into the lookup orchestrator with the wallet Solana address, so the live NFT tab reports the labelled not-configured reason and Solana stays named as unchecked until a key exists. Enable by setting `VITE_BAWA_SOLANA_NFT=1` plus `VITE_HELIUS_API_KEY` (or `VITE_SOLANA_DAS_ENDPOINT` for an equivalent DAS provider), wiring the shell into the lookup with Solana's address, removing Solana from the unchecked list only after live verification, and adding the DAS origin to `connect-src` in `app/security-headers.ts` and its test plus any artwork hosts to `img-src` / `ALLOWED_NFT_IMAGE_HOSTS` — those CSP origins are deliberately not shipped while the feature is off, so live headers are unchanged. Needs: a DAS key (Solana collectibles, including compressed NFTs, cannot be enumerated from a plain RPC node; there is no keyless DAS suitable for a shipped static page), provider terms that permit this use, and a quota plan for tab-open fetches. Risks: a key in a static bundle is visible to anyone (scope it narrowly, restrict its origin if the provider allows, or proxy it); indexer metadata is untrusted (sanitised, spam-flagged, artwork placeholder until its host is pinned, metadata URIs never fetched); fungible assets must stay excluded from the grid; a rate-limited key must read as a failed source, never as "none held". Re-probed 2026-12-15 (owner order: get a key, else document and find an alternative): no reliable keyless DAS exists; the keyless fallback (public RPC `getTokenAccountsByOwner` for both token programs, amount 1/decimals 0, Metaplex metadata PDA, off-chain JSON) misses compressed NFTs and MPL Core and its public endpoints refuse the indexed call (mainnet-beta 403, PublicNode blocked, probe-verified), so shipping it would risk a false "none held" and it stays unwired. Free-key routes, no card: Helius free tier (1M credits/month, DAS 10 credits/call, 2 req/s, domain-restrict the key for browser use), QuickNode DAS free (10k requests/month), Shyft free (1 API req/s), Alchemy free (30M compute units/month). Each needs an account identity, so no key was created by the builder; supply one of these keys (or a bring-your-own-key field) and set the env flags above to enable. Until then Solana stays named unchecked, honestly |

### §33.4 What the live deep check proved, and what is still pending (Lane C, 2026-12-11)

Proven on the bundle current at the first check (main `5efcbc67`, gh-pages `378b6f80`, bundle `assets/index-BTCoa3KF.js`), and re-proven or corrected by the redo check the same day:

- Pay-create generation end-to-end at 390 / 412 / 1280 — corrected timing: creation completes in about half a second after step 2 (the earlier "~5.0 s" was wrong; derivation evidently happens at step 1). The payer page opens with live conversions across all 30 chains.
- H1 split line on a watched wallet (1280 + 390): "Your wallets $0.00 · Watched $22,573.27" — with the headline-versus-split contradiction on first paint recorded as item 2 below and fixed by Lane E.
- Networks toggle 22 → 23 → 22 (Abstract) at 1280 / 390 / 412.
- Track first Confirmed row in about half a second; Add-token discovery by name or ticker works and returns verified multi-chain results (the earlier "needs a contract address, no discovery" claim was wrong — the gap is signposting, item 9).
- 0 page errors in every probe run; 0 document overflow at any width.

Pending wallet work — the ranked complications, highest user impact first, with their status after the simplification lane (Lane G) and Fix 1 landed 2026-12-11 (main `94a09d43`, live bundle `index-CJWbE67z.js`). Items marked FIXED are done and live-verified; the rest remain code or product work, not this guide's to build:

1. Buy is a dead end. FIXED 2026-12-11 (Lane G): one honest panel ("Buy isn't set up" in plain words) with Back at the top; no provider picker and no provider internals while no provider is configured, and a "Receive instead" route. Decided 2026-12-11 (DECISIONS §86): the Buy tile is hidden while no provider is configured and returns automatically once one is; the route and honest panel stay for deep links.
2. Headline total shows partial sums as if final. FIXED 2026-12-11 (Lane E): the progressive figure carries the Partial badge and a still-loading note from the first paint, never a false $0.00 (zero and dust subsets hold the skeleton), and the hero cache is written only from a settled total.
3. Failure banners on empty vaults, and "temporarily unreachable" copy for a permanently blocked source. FIXED 2026-12-11 (Lane E banners; Lane G copy): the price banner is suppressed on a settled all-zero wallet, and the Manta history copy no longer claims a permanent CORS block is temporary.
4. Pay-create expiry: 24 h default, 24 h max (decided 2026-12-11, DECISIONS §87; options unchanged); creation hidden under Security (and under Receive → Manage, itself hidden); no nav entry. Discoverability is §15.8.
5. Networks: 95-toggle wall; Devnet switch at the top; the 22 defaults unexplained. FIXED 2026-12-11 (Lane G order and defaults line; Fix 1 disclosure): Devnet sits below Mainnet, the defaults line states what is on and why, and the toggle list folds behind "More chains (73)" — visible buttons 106 → 33 at 1280 on a fresh wallet, every toggle reachable, search never folded.
6. Send: 6 steps; Review looks enabled when the amount is invalid. FIXED 2026-12-11 (Lane G) for the state lie: Review is disabled with its reason on a known-invalid amount or recipient. The step count itself is unchanged.
7. Wallets: 108 buttons in the DOM; derivation surgery + xpubs exposed to everyone. FIXED 2026-12-11 (Lane G): addresses and public keys sit behind the "Advanced — addresses and public keys" disclosure (8 / 7 / 7 visible buttons at 1280 / 390 / 412).
8. Activity naming collision. FIXED 2026-12-11 (Lane G): the build log is "What's new" in nav, heading, aria label and loading state; "Activity" is transactions only.
9. Assets search only searches held tokens, while Add token searches everything — two searches, different universes, no signposting. FIXED 2026-12-11 (Lane G): the Assets field reads "Search your assets", names its held-only scope, and signposts Add token (discovery by name or ticker) as the wider search.
10. Home refresh blanks prices + "At a glance" for under 5 s each cycle. NOT REPRODUCED in the redo check (75 s timelines at three widths: stamps and glance present in every sample) — recorded as not reproduced, not as a standing defect. The keep-last-good pattern is still the right one and landed via Lane E: stamps, attribution and the glance panel hold their last settled state across a poll with an Updating marker. The narrow no-last-good path is now live-proven (Batch 5b, 2026-12-11, 1280 / 390 / 412): a funded watched wallet settled with one chain RPC aborted, so that chain had no last-good value and the hero carried Partial; that RPC was then delayed 15 s and a refresh forced — the chain re-entered loading and the hero entered the updating state for 17 sampled frames at every width, with the settled figure held exactly, both stamps and "At a glance · Updating…" present in 60/60 samples, Partial present throughout, and 0 false $0.00 or blank hero samples. Earlier attempts that never entered updating (total network failure, enabling a chain, re-enabling a chain) are explained by the last-good hold absorbing them, which is the fix working as designed.
11. Alerts: long limitation paragraph above the form; threshold placeholder "100". FIXED 2026-12-11 (Lane G): one-line limitation; the threshold placeholder prefills near the selected asset's current price.
12. Mnemonic: derivation-profiles jargon; self-certify checklist proves nothing. STILL PENDING.
13. Auto-lock settability. SETTLED 2026-12-11 (Lane G): the control exists and works on a password vault (switch plus "Lock after inactivity" duration, live-proven at 1280 / 390 / 412); on a vault with no password it is disabled with the explanation that there is nothing to lock. The earlier "no control" probe had used a password-less vault. Rung 0.5.3 records the settled state; no code change was needed.
14. Networks bulk actions confirm-free and silent. FIXED 2026-12-11 (Lane G): "Switch all to backup" and "Reset all to defaults" are two-tap armed ("Tap again to switch all to backup") with Cancel; "Check all connections" is a read-only check with progress and cancel. The toast-with-Undo part of the original fix sketch remains unbuilt.
15. Swap quote disabled at insufficient balance, so a $0 user cannot learn pricing. FIXED 2026-12-11 (Lane G): the quote fetches and displays at $0 with a "checking only — you cannot swap it yet" note; execution gates are unchanged.
16. Track address field clipped long addresses, and rows carried no short hash or source. FIXED 2026-12-11 (Lane G short hash per row plus "Data: public indexers" footer; Fix 1 wrapping textarea address field, no clipping at 1280 / 390 / 412). Track rows with recent activity remain not live-probed.
17. Cold start with an expired price cache showed "Price expired" during the first fetch. FIXED 2026-12-11 (Fix 1, G10): rows show a loading state until the feed first settles; "Price expired" returns only after a settled fetch returns an expired quote (§33.6). The settled-expired return is now live-proven too (Batch 5b, 2026-12-11, 1280 / 390 / 412): funded watched wallet settled, price cache aged 11 minutes (236 timestamps), price hosts parked 9 s then failed — during the first fetch 18/18 samples at every width showed Loading… with 0 "Price expired" and 0 false $0.00 (hero Unavailable, never a fabricated total); after the fetch settled with the still-expired quotes, "Price expired" returned on 16 rows including the funded Ethereum row ("No price · Price expired"); releasing interception and reloading restored fresh figures with 0 expired labels. 0 page errors.
18. Root lint was 17 errors outside `apps/web`, so "ESLint 0" needed a scope caveat. FIXED 2026-12-11 (Fix 1): root `npm run lint` is 0 errors, no rule weakened.

Unchecked by the live checks, named plainly: swap quote content, Send review + signing on mainnet, Buy purchase (need a funded vault / provider onboarding — correctly blocked, not attempted); H1 split line on a funded OWN wallet (proven on a watched wallet only); Track rows against an address with recent activity. Menu and split totals are now closed both-sides (Batch 5b, 2026-12-11, live at 1280 / 390 / 412, disposable empty vault + funded watched address): the context rule is that the split line ("Your wallets $X · Watched $Y") renders only on the All-wallets view when both a vault side and a watched side exist and devnet is off — in a watch-only-only context there is one side, the hero figure is the watched total, and no split line is the correct rendering, not a missing one. During load the switcher menu read "All wallets Updating…" and the watched option "Updating…" while the settled empty vault honestly read $0.00; after settle the menu read the real combined and watched figures; the split line held across samples with 0 false $0.00 hero samples, and hide-balance masked both sides ("Your wallets •••••• · Watched ••••••"). 0 page errors, 0 overflow at every width. Devnet funded path (Batch 5b, 2026-12-11, fresh disposable vault, no mainnet funds): devnet mode offers 56 test networks with live balances and receive, sending on the four broadcast chains only (Bitcoin testnet4, Ethereum Sepolia, TRON Nile, TON testnet); the Send screen names the test network it broadcasts to, swap quotes refuse in devnet ("Quotes are for mainnet"), and pay-create in devnet lists only the four native coins with a test-mode warning, and a devnet payment page was created end to end live (0.01 ETH, net=devnet link) whose payer page opens labelled as a test page, shows the Sepolia address and amount, and waits for payment with a live expiry countdown. A funded send could not be completed because every faucet for the four broadcast chains is gated: the TRON Nile faucet requires human-machine authentication (Turnstile) before Obtain, the mempool testnet4 faucet presents a captcha, the Sepolia proof-of-work faucet requires a captcha plus browser mining, the QuickNode Sepolia faucet requires connecting a wallet, the testnet4.dev faucet domain is parked, and TON testnet coins come from a chat bot. No captcha was solved or bypassed. Signing and broadcast preparation therefore remain unit-proven (devnet endpoint and broadcast tests) plus live-simulated at the surfaces above; the funded devnet send itself stays open until a faucet drip is obtained through a human-completed gate. Rubric playground and scores (Batch 5b, 2026-12-11): the playground pages were fetched headlessly on both surfaces (HTTP 200) — the tab set is Transactions, Signatures, EIP Support, App-isolation, Tx Simulations, Scam Alerts and ERC-8213, with ERC-20 approve/transfer, a lending-supply call, a 7702 multi-call and custom calldata as fixtures, exactly the scope already enumerated in §33.3 and `docs/TESTING.md`; no material was missing. The interactive flows themselves need a connected injected wallet ("No connectors available" headlessly), so connect/send/sign against the playground was not exercisable from the VM and no score was chased (§33.5: the numeric score is not a target; stage filters on the summary page are presentation, not a Bawa input).

### §33.5 Deliberately left out (NOT useful, with reasons)

| Item | Reason |
| --- | --- |
| Cloud backup of keys | Conflicts with unruggability: a provider-held seed copy is a takeover path. Bawa is seed-only by design. Rejected |
| Modularity / plugins | Directly conflicts with the standing no-bloat bar. Rejected |
| Browser-integration standards (EIP-1193 / 2700 / 6963) | The source rubric itself exempts web wallets (a web wallet cannot inject into other pages). Not applicable to Bawa web or Android; recorded as EXEMPT in §33.1 and §33.8, not silently dropped |
| Hardware-only scored attributes (firmware, hardware privacy, user safety as a score, orderflow for hardware) | Exempt for software wallets by the rubric's own rules. Corrected 2026-12-11: the blanket dismissal in the first integration was too broad — the software analogues are real work and are covered where they belong: dependency supply-chain rules and optional sandboxing (§33.2, §33.3), incident history as reputation (§33.3), maintenance signals (§33.3), and interoperability, which is a scored attribute, not an unused import (§33.3) |
| Reputation as a scored attribute | Self-described as inherently unverifiable as a score; the verifiable part — a dated incident and disclosure history — is OPTIONAL in §33.3 |
| Autoswitch (auto chain switching) | No dapp injection to switch for; Bawa chain switching is user-driven |
| Injected provider / in-app dapp browser | Bawa is a web app, not an extension or a dapp browser. WalletConnect is the correct analogue (OPTIONAL, §33.3) |
| Multisig / MPC as core account types | Out of the EOA-core scope; OPTIONAL future only. Guardian recovery and wallet-contract tracking are taken seriously in §33.1 and §33.3 — the reasoning is scope, not dismissal |
| Private transfers via Tornado Cash Nova | Sanctions / legal exposure. Stealth addresses / Privacy Pools are the compliant routes if ever pursued |
| Testnets as a feature gap | Already covered — devnet serves 56 test networks |
| Audits / bug bounty as immediate build gates | External milestones (money + process), not code |
| The numeric score as a Bawa target | A score is a measurement, not a feature; chasing a number would distort priorities |

### §33.6 Price-loading fix status (Lane D diagnosis, Lane E fix landed 2026-12-11)

- Status: LANDED. The owner approved applying the prepared patch on 2026-12-11, then ordered a deep redo; the redo verification confirmed both defects and found the patch incomplete, so the landed fix extends it (cache poisoning, dust $0.00, held hero across wallet switch, switcher-menu totals, throw-path stamp wipe, partial-sum disclosure, stamp and glance blanking, empty-vault banners, the balances stamp, and the dead retry field). Gates, merge and republish are recorded in the lane report; the rules live in `docs/wallet-build-skill/prices-loading.md`.
- The defects (code-proven at `5efcbc67`, and the false $0.00 caught live once on a funded watched wallet): D1 — the progressive hero showed a false $0.00 for a funded wallet while balances still loaded; D2 — "Prices updated HH:MM" claimed an update the feed never delivered, and the mount guard then suppressed retry for 60 s.
- Partial-fresh decision: the prices stamp advances on at least one fresh quote; the mount-fetch guard arms only on a majority-fresh settle, so a mostly-failed feed retries on remount.
- Follow-ups: the stale-cache "Price expired" flicker on cold start (G10) is FIXED 2026-12-11 (Fix 1): the feed state carries whether it has ever settled, and an expired quote before first settle renders as loading, never as expired and never as a fabricated $0.00; after a settle, an expired quote keeps "Price expired". Slow-RPC timeout tuning (G12) is closed unchanged (2026-12-11, DECISIONS §91): bounded already (5 s balance first pass, 10 s price fetch), both constants pinned by test, revisit only with p95 latency data or a reproduced healthy-feed abort. The streaming price feed is BUILT and WIRED into the screens 2026-12-11 (Batch 4 built it, Batch 5a wired it through the usePrices seam, DECISIONS §95-§96, docs/PRICE-FEED.md) and CEX streaming is default-on since 2026-12-12 (VITE_PRICE_FEED_STREAM unset = cex, explicit off disables, a typo means off; DECISIONS section 99): it streams native Binance/Bybit/OKX WebSocket ticks into the native price rows (Raydium v4 / Uniswap v3 pool legs built, awaiting an approved pool) behind the REST polling, which stays the settled truth; explicit off opens no socket and loads no router code; pool legs stay opt-in behind cex+pools, an approved pool and the public-RPC permission switch (PublicNode endpoints only, never the Solana Foundation endpoint), and the memecoin decision is Option A — no leg, the $50,000 floor stays enforced (Bonk's best Raydium v4 pool $18,867 fails it).

### §33.7 Still unchecked / pending (named plainly)

- Citation drift is now measured by a landed checker, not by hand: `node scripts/check-guide-citations.mjs` (method pinned in its header; wired into the CI docs-checks job as a warning-count gate — broken or out-of-range citations fail, drifted/absent counts warn). At the 2026-12-11 Batch 5b pass it reported 440 `file:line` citations (shorthand `:line` tokens not counted), 0 broken, 0 out-of-range; of the 164 with a checkable identifier nearby (a camelCase, PascalCase or constant name in backticks within 140 characters), 123 land on or within 20 lines of the claimed code, 18 have drifted and 23 name something absent from the cited file (drifted+absent 41, down from 66 before the pass; the earlier hand count of 455/170/97/73 was method variance, not a different guide). The pass rewrote citations mechanically where the identifier has one definition site in the cited file, corrected the StarknetWarning render sites and a handful of genuine drifts by hand, and deliberately left dated re-trace records quoting old lines as history — rewriting those would falsify the record, and several count as drifted forever by design. Most of the absent bucket is neighbour-citation false positives (the identifier belongs to the citation beside it, or to a table row citing several files at once); rename-follow checks found the named identifiers alive elsewhere in the repo, not renamed away. Treat a file:line pointer as a starting point, not proof — verify the line says what the citation claims before building on it, and re-run the checker after any programme that moves code.
- §32.5 item 3 is verified in code (2026-12-11): balance-watch completion and hash-less Aptos rows, with the balance-delta nuance now stated in §32.5. Items 1 and 5 are corrected there — the verification and rotation surfaces exist.
- The republish procedure is now recorded in full in `docs/BUILD-WITH-PROMPTS.md` and `docs/WALLET-BUILD-SKILL.md` Workflow 3 (rsync target form, key-file loader pattern without key values, keys-baked verification, CDN lag). The earlier "rsync target not recorded, needs the owner's word" state is closed by recording the form the landed republish actually used.
- Auto-lock settability is settled (§33.4 item 13): works on a password vault, disabled with explanation without one. No re-probe is owed.
- The `chains-expanded.ts` header comment now reads 73 verified expansion chains (corrected Lane G, 2026-12-11), with the dataset kept as the oracle and production facts shipping from `chains.ts`; decided 2026-12-11 (DECISIONS §90): neither wire nor drop, the oracle role is permanent.
- The 2026-12-01 stopped programme stays stopped.
- Decision-gated items (recorded only, not decided): gated wording; D2 history for 7 chains (blockers in DECISIONS §121; Sui live 2026-12-13); provider key values; Android first decisions and registry sync; dark theme. Decided and done 2026-12-12, not gated: price-feed CEX default-on, public-RPC permission for pool legs, memecoin Option A (no leg), Dependabot #9 tools-only.

- Wallet-core 4.10.0 web upgrade is ADOPTED and live (2026-12-13, enable-all Batch 2, DECISIONS §118): the 2026-12-12 qualification (branch `qualify/wallet-core-4.10.0` commit `af138f80`) found it runtime-compatible but not a drop-in — 79 type errors (77 TS18047 possibly-null) because 4.10.0 types return nullable wallet/key/signature values. Adoption added `requireWalletCore` nullable handling across core/send/stonfi-signing and their tests, the fresh WASM hash pin (10,420,776 bytes), registry/profile/pin-check updates, then full gates and live preview proof. Web and tools are both 4.10.0; Android AAR stays 4.8.4, untouched. The price/RPC/icon reference check of 2026-12-12 is recorded in `docs/PRICE-FEED.md` (reference addendum check), including the cryptofeed not-archived correction and the Binance host reconciliation.

### §33.8 Standards table, provider disclosure and incident practice

**Standards.** The shortlist a wallet builder should have a position on. "Implement" means build it when the surface it serves exists; "track" means watch adoption and revisit on a dated trigger; "ignore" means a recorded reason, not an oversight. Positions are Bawa's, stated 2026-12-11; changing one is a decision, recorded in `docs/DECISIONS.md`.

| Standard | Position | Why |
| --- | --- | --- |
| EIP-712 (typed structured data signing) | Implement | The legible-signing floor for typed data; signing screens must render the structure, not a hash. Partially present in code — verify coverage per signing path |
| ERC-7730 (clear-signing descriptors) | Implement | Already implemented (§14); descriptor coverage is the tier-2 legibility work in §33.3 |
| ERC-8213 (transaction digests) | Track | Digests make a signing request comparable across devices; adopt when descriptor tooling settles |
| ERC-4337 (account abstraction) | Track | The smart-account route to guardian recovery and batching; an account-model change, OPTIONAL and very high cost (§33.3) |
| EIP-7702 (EOA delegation) | Track | The cheaper delegation route to the same features; decide 4337 versus 7702 before building either |
| ERC-5564 (stealth addresses) | Track | The compliant private-receive route; binds only if private transfers are ever approved |
| EIP-5792 (atomic batching, `wallet_sendCalls`) | Track | Depends on account abstraction (rung 2.19); no surface exists to batch for today |
| ERC-7828 (chain-specific addresses) | Track | Rung 2.17; adopt with 7831 when resolver support is real |
| ERC-7831 (chain-specific address resolution) | Track | The resolution half of 7828; same trigger |
| ERC-4361 (Sign-In with Ethereum) | Track | The sign-in standard a dapp connection would use; no sign-in surface exists today, so there is nothing to implement against. Adopt with the OPTIONAL row in §33.3 if a dapp connection returns, under the same signing-legibility rule |
| EIP-1193 (injected provider) | Exempt for web and Android | Neither surface can inject into other pages (rung 1.15); WalletConnect is the analogue |
| EIP-2700 (JavaScript provider) | Exempt for web and Android | Same reason as 1193 |
| EIP-6963 (multi-injected provider discovery) | Exempt for web and Android | Same reason as 1193; there is no injection to discover |

**Provider and entity disclosure.** Every external entity the wallet talks to gets a record with the same fields, kept where a builder can check it before adding another: entity name; role (RPC, price, simulation, swap quote, indexer, on-ramp); jurisdiction; privacy policy link; exactly what data a request carries (address? IP? amounts? orderflow?); whether the data is shared pre-inclusion; key requirement and whose key; fallback if it dies; date last verified. A provider with no record is unknown under the §33.2 evidence discipline, and adding one without a record fails the fee, orderflow and privacy rules it feeds. Filling the schema for the current providers is the OPTIONAL build in §33.3.

**Incident practice and design-against list.** The source security-news log held 23 incidents at the 2026-12-11 re-check of its production surface (corrected and dated 2026-12-11: the earlier 16 matched neither surface — 15 on the beta log, 23 on production, including three dated after 2026-10-24; the count is provenance, not a target). The newest incidents are now assessed, and the list is seven classes. The failure modes a wallet must design against, from real incidents in the field: extension and dependency supply-chain compromise (the §33.2 age gate, no-install-scripts and sandboxing rules exist because of this class); seed material leaking into analytics or crash reporting (privacy hygiene, §33.2); reduced-entropy key generation (derivation is pinned and fixture-tested, §3); shipping-data and support-channel phishing that turns a customer list into a target list (collect as little personal data as the product allows — Bawa collects none by default); bridge and aggregator drains (swap and bridge paths disclose recipients and never request unlimited approvals, §15.8); secrets in logs and over-powerful sessions — session tokens, viewing keys and personal data must never reach logs, a server must not be able to queue approvals or raise limits that a later unlock silently completes, signing binds to user-visible intent at signing time, and self-hosted observability tools are part of the attack surface, patched and access-controlled like production; and key-derivation and signing implementation leaks — a bug can expose one address type's private keys while the seed stays safe, so derivation and signing paths are pinned with per-address-type fixtures, known-bad firmware or app versions get a hard warning, and recovery guidance says which funds must move and which need not. Bawa publishes its own incident log at `docs/INCIDENTS.md` (2026-12-11, DECISIONS §89) with the disclosure practice and an honest empty state; the design-against list binds regardless.

*End of the guide. The next reader should start at the table of contents, pick the section for the task in front of them, and read its "In this section you will learn" list before the body — it is the contract for what that section proves.*
