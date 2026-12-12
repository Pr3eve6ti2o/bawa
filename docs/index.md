# Documentation index

This index is the single entry point for Bawa documentation; the root [README.md](../README.md), [WALLET_BUILDER.md](../WALLET_BUILDER.md), and [docs/README.md](README.md) each point here.

This index maps Bawa's wallet reference and AI Wallet Builder: where to start, where the implementation lives, what has been checked and what remains open. It is organised by purpose, after Diátaxis: tutorials teach by doing, how-to guides solve a task, reference states facts, explanation builds understanding. Current state 2026-12-12: UI-upgrade batches 0-10 merged on main `bb2b20bf` (live `index-Comd5PmR.js`), batch 11 docs/CI sync; counts 95/73/71/30, NFT 16 checked / 79 not checked, price streaming default-on, Buy on `/buy`, Vitest 200 files / 5,146 passed, mocked E2E 37 passed. Older statuses below reflect the evidence recorded on 10 November 2026, with re-verifications through 3 December 2026 named below (root suite 429 ok + 28 PASS register-links (457 checks), re-run 2026-12-03 at the merged fix-audit-3 tip `9a8c5477` on mild-elm; web vitest 187 files — 4,822 passed + 5 skipped at main `5937f5d4`, 2026-12-07 (receive-fit merge, gates 14/14 PASS; test-file count re-counted first-hand in this lane: 187 `*.test.*` files under `apps/web/src`); was 187 files — 4,817 passed at main `61e9479d`, 2026-12-06 (Deep Audit 3); was 187 files — 4,802 passed at main `dd547199`, 2026-12-06 (Deep Audit 2 follow-up); was 185 files — 4,778 passed + 5 skipped at main `e3b89f10`, 2026-12-06 (Deep Audit 2); was 185 files — 4,756 passed at main `28747a36`, 2026-12-06 (UI + Docs 20h); was 184 files — 4,722 passed + 5 skipped at main `506b5d7f`, 2026-12-05 (Unslop deep pass); was 184 files — 4,722 passed + 5 skipped at main `1f8bcb64`, 2026-12-05 (docs-refresh-3, registry regeneration + G-02); was 172 files — 4,463 passed + 5 skipped at main `d436dfe3`, 2026-12-04 (fix-remainders merge, CI run 47204035334 attempt 2); was 171 files, 4,393 passed + 5 skipped at the merged fix-audit-3 tip, 2026-12-03; was 164 files, 4,182 passed + 5 skipped at the fix-audit-3-b tip, 2026-12-02; the earlier `0a1963f2` pass was 163 files, 4,141 passed + 5 skipped; the earlier loud-stone pass was 130 files, 3,591 passed + 5 skipped, 0 failed, gates at token-gaps `75429bb9`, 2026-11-29. Phase 11 re-verified on merged main `41091d58` (2026-12-01, `docs/DECISIONS.md` §81): web vitest 149 files, 3,960 passed + 5 skipped, 0 failed; root suite 449/449 (the 448 figure this index previously stated was the `23ed9952` count — correction 2026-12-02, fix-audit-2 Lane A); Gradle 381/381 ×2; bundle 5,073,206 / 6,000,000 (`index-BXoaQnSf.js`, main `5937f5d4`, 2026-12-07, receive-fit); was 4,928,590 / 6,000,000 (`index-CIFdVPkO.js`); synthesis verification 2026-12-01 (main `4ad09ebf`): four root suites pass (android-registry 18/18, web-xpub-privacy 2/2, t43-web-label 3/3, web-csp 4/4); Android `./gradlew testDebugUnitTest` 335 tests, 0 failures — re-counted and re-executed 2026-12-02 at the fix-audit-3-b tip, fix-audit-3 Lane B, 317 app + 18 core, testDebugUnitTest 317/317 + testReleaseUnitTest 317/317 + core testDebugUnitTest 18/18); passing local checks does not establish mainnet readiness. How the docs are organised, written and checked is [DOCUMENTATION.md](DOCUMENTATION.md).

How to use this index: if you are an agent (or a human in a hurry), read [Start here](#start-here) and stop — it names the smallest high-signal set. If you are learning, follow [Tutorials](#tutorials--learn-by-doing). If you have a task, go to [How-to guides](#how-to-guides--accomplish-a-task). If you need a fact, go to [Reference](#reference--accurate-information). If you need the why, go to [Explanation](#explanation--concepts-context-reasons). If you need the current measured state (test counts, bundle, live bundle), read [The builder](#the-builder) and [Evidence and gates](#evidence-and-gates); if you need what is still open, read [Open items](#open-items). The [Project structure](#project-structure) at the end is the counted file map of the whole tree. Every entry carries an evidence label — `DOCUMENTED_NOT_TESTED` means written down, not run; `IMPLEMENTED_AND_VERIFIED` means built and checked within the scope the entry names.

## Contents

- [Start here](#start-here)
- [Tutorials — learn by doing](#tutorials--learn-by-doing)
- [How-to guides — accomplish a task](#how-to-guides--accomplish-a-task)
- [Reference — accurate information](#reference--accurate-information)
- [Explanation — concepts, context, reasons](#explanation--concepts-context-reasons)
- [The builder](#the-builder)
- [Evidence and gates](#evidence-and-gates)
- [Open items](#open-items)
- [Project structure](#project-structure)

## Start here

- **For agents (and humans in a hurry)**, the smallest high-signal set first: [AGENTS.md](../AGENTS.md) (repo rules), [llms.txt](../apps/web/public/llms.txt) (agent-readable map, generated, never hand-edited; see [DOCUMENTATION.md](DOCUMENTATION.md)), this index, then [BUILD-WITH-PROMPTS.md](BUILD-WITH-PROMPTS.md) to build (the ordered prompt sequence), and [CREATE-THIS-SPEC.md](CREATE-THIS-SPEC.md) (the full spec, §0–§33) for the capability in front of you. Detail just-in-time, never the whole corpus up front.

- [AGENTS.md](../AGENTS.md) — `DOCUMENTED_NOT_TESTED`: read first for repository instructions.
- [Build with prompts](BUILD-WITH-PROMPTS.md) — `DOCUMENTED_NOT_TESTED`: the ordered copy-paste prompt sequence for building the web or Android wallet, the Android first decisions, and the complete republish procedure. Start here to build.
- [WALLET_BUILDER.md](../WALLET_BUILDER.md) — `DOCUMENTED_NOT_TESTED`: route a request through the builder.
- [CREATE-THIS-SPEC.md](CREATE-THIS-SPEC.md) — the single "create this" specification: every capability as explicit, ordered, machine-readable instructions with real files, numbers and constraints, each section traced to repo evidence; Part A sections (Bitget verifier, Cardano/Starknet/Kaspa, Coinbase Onramp, Shamir, ERC-7730) have all landed; WalletConnect was REMOVED in the providers programme (2026-11-26), not implemented. Read this with `WALLET_BUILDER.md` and `AGENTS.md`.
- [Wallet inventory](WALLET-INVENTORY.md) — `DOCUMENTED_NOT_TESTED`: the counted state of the live web wallet, 95 chains, 30 with verified history, 7 buy providers on `/buy`, 4 swap providers, plain Receive QR card (7 exporter templates), every claim traced to its file. Read this before describing the wallet from the spec alone.
- [Free or Paid](FREE-PAID-GUIDE.md) — `DOCUMENTED_NOT_TESTED`: every step of building and running a Bawa wallet, written twice, Free and Paid side by side, with a decision table per chain and per service for the 30 payable chains, copy-pasteable setup, and the BSC/Base lesson. Read this before you choose an RPC, an indexer, or a price feed.
- [Implementation plan](AI-WALLET-BUILDER-IMPLEMENTATION-PLAN.md) — `DOCUMENTED_NOT_TESTED`: Phases 0–10, evidence vocabulary and outstanding milestones.
- [Workflow command](../scripts/build-wallet.mjs) — `IMPLEMENTED_AND_VERIFIED` for sample request 1 (Create a Web wallet: 3/3 steps VERIFIED) and sample request 3 (Create a multi-chain wallet: 6/6 steps VERIFIED). Sample request 2 (Create an Android wallet) is rejected by the planner (`create: NOT_SUPPORTED` \u2014 the Android starter cannot create a wallet on-device); the starter is scaffolded explicitly with `node scripts/generate-project.mjs android-wallet`. Exercise dates are not stated in this index.
- [README](../README.md) — `DOCUMENTED_NOT_TESTED`: the front door — what Bawa is, quickstart, and where to go next.
- [Full manual (preserved README)](README-FULL.md) — `DOCUMENTED_NOT_TESTED`: the previous README (1,256 lines / 74,107 bytes at b438d3a7), an expanded manual verified 2026-11-10 — preserved as README-FULL.md, now 1,333 lines / 89,170 bytes at docs-refresh-3 (2026-12-05; was 1,333 lines / 89,229 bytes at the docs-refresh-2 rebase onto cafe6cf0, 2026-12-04; was 1,333 lines / 89,029 bytes at the docs-refresh-2 first pass, 2026-12-04; was 1,329 lines / 86,738 bytes at the Lane G merge, 2026-12-03; was 1,327 lines / 85,390 bytes at the fix-audit-3 merge, fix-audit-3 Lane F; was 1,326 lines / 83,940 bytes at main `4f9b33d9`; was 1,324 lines / 82,437 bytes; updated by docs-refresh-2, 2026-12-04, and by fix-audit-3 Lane F, 2026-12-02, audit-redo finding 1F-F15, and by fix-audit-3 Lane B, 2026-12-02, C-H02/C-H04/C-M50) — substantially reworked from the e3b65fb8 root README, not a verbatim copy.

## Tutorials — learn by doing

Numbered labels (Doc 01, Doc 02, and so on) follow the guide sequence in docs/01 to docs/16; the unnumbered entries below (Web wallet, Android wallet, Mainnet) are platform references, not steps in that sequence.

- [Doc 01, Fundamentals](01-fundamentals/README.md), `DOCUMENTED_NOT_TESTED`.
- [Web wallet](web-wallet/WEB-GUIDE.md) — `DOCUMENTED_NOT_TESTED`: specialist guide; verified starter checks are listed below.
- [Android wallet](android-wallet/ANDROID-GUIDE.md) — `DOCUMENTED_NOT_TESTED`: specialist guide; the Android Add path remains `UNVERIFIED`.

## How-to guides — accomplish a task

- [Doc 04, Wallet Generation](04-wallet-generation/README.md), `DOCUMENTED_NOT_TESTED`.
- [Doc 05, Watch-only Derivation](05-watch-only/README.md), `DOCUMENTED_NOT_TESTED`.
- [Doc 05, Watch-only, GUI workflow](05-watch-only/gui-watch-only-workflow.md), `DOCUMENTED_NOT_TESTED`: TON GUI watch-only import procedure; M-39 OPEN, no verified withdrawal.
- [Doc 05, Watch-only, TON testing](05-watch-only/ton-watch-only-testing.md), `DOCUMENTED_NOT_TESTED`: TON watch-only wallet options, compatibility evidence and safe import procedure (lane T24).
- [Doc 06, Wallet Tracking](06-tracking/README.md), `DOCUMENTED_NOT_TESTED`.
- [Doc 07, Payment Tracking](07-payment-tracking/README.md), `DOCUMENTED_NOT_TESTED`.
- [Doc 08, Security & Recovery](08-security-recovery/README.md), `DOCUMENTED_NOT_TESTED`.
- [Doc 09, Signing, Descriptors, PSBT & Hardware](09-signing-and-hardware/README.md), `DOCUMENTED_NOT_TESTED`.
- [Doc 10, Operations & Testing](10-operations-and-testing/README.md), `DOCUMENTED_NOT_TESTED`.
- [Doc 14, Wallet App Implementation](14-wallet-app-implementation/README.md), `DOCUMENTED_NOT_TESTED`.
- [Refresh failure runbook](runbooks/refresh-failure.md) — `DOCUMENTED_NOT_TESTED`: refresh failure states and triage.
- [TON refresh runbook](runbooks/ton-refresh.md) — `DOCUMENTED_NOT_TESTED`: TON flakiness.
- [Price feed runbook](runbooks/price-feed.md) — `DOCUMENTED_NOT_TESTED`: price feed by reference only.
- [RECOVERY](RECOVERY.md) — `DOCUMENTED_NOT_TESTED`: recovery guidance, via the reference catalogue.
- [Create the example wallet](CREATE-EXAMPLE-WALLET.md) — `DOCUMENTED_NOT_TESTED`: create the pre-built example web wallet from a clean checkout.

## Reference — accurate information

- [Doc 02, Chain Guides](02-chains/README.md), `DOCUMENTED_NOT_TESTED`.
- [Wallet inventory](WALLET-INVENTORY.md) — `DOCUMENTED_NOT_TESTED`: the counted state of the live web wallet (25 routes, 95 chains, 30 with verified history; screen-component count removed 2026-12-11 as stale — see WALLET-INVENTORY.md), every claim traced to its file; the screen-by-screen source for the gaps the rewrite feeds in.
- [Wallet UI templates](WALLET-UI-TEMPLATES.md) — `DOCUMENTED_NOT_TESTED`: ten new screen templates T9–T18 (Staking/Earn, NFTs, Buy/Sell, Networks and wallets management, Address book, Price alerts, Lock/Unlock, Connect wallet and dApp signing, Account panel, Multisig) from 20 verified GitHub UI repositories, with licences and reuse warnings.
- [Free infrastructure](FREE-INFRASTRUCTURE.md) — `DOCUMENTED_NOT_TESTED`: 47 verified free providers (16 RPC, 13 price/market-data, 14 explorers/indexers, 4 other), each with its free limit read from the provider's own page 2026-12-07; the newer check where its figures differ from `FREE-PAID-GUIDE.md`.
- [Free or Paid](FREE-PAID-GUIDE.md) — `DOCUMENTED_NOT_TESTED`: Free and Paid paths side by side for every chain and service; the per-chain decision table for the 30 payable chains.
- [Doc 03, Tool & Repository Map](03-tools-and-repositories/README.md), `DOCUMENTED_NOT_TESTED`.
- [Doc 11, Trust Wallet Core & Independent Verification](11-trust-wallet-and-independent-verification/README.md), `DOCUMENTED_NOT_TESTED`.
- [Doc 12, Chain Registry & Asset Metadata](12-chain-registry-and-assets/README.md), `DOCUMENTED_NOT_TESTED`.
- [GLOSSARY](GLOSSARY.md) — `DOCUMENTED_NOT_TESTED`: terminology, via the reference catalogue.
- [FAQ](FAQ.md) — `DOCUMENTED_NOT_TESTED`: common questions, via the reference catalogue.
- [FURTHER-READING](FURTHER-READING.md) — `DOCUMENTED_NOT_TESTED`: supporting reading, via the reference catalogue.
- [References](REFERENCES.md) — `DOCUMENTED_NOT_TESTED`: supporting sources.
- [Engine reproducibility](engine-reproducibility.md) — `IMPLEMENTED_AND_VERIFIED`: engine smoke suite 457 checks pass (429 smoke + 28 register-links, 0 fail, re-run 2026-12-03 at the merged fix-audit-3 tip `9a8c5477` on mild-elm, Node v22.23.4; was 455 at the fix-audit-3-b tip, re-run 2026-12-02; was 440 at the 2026-11-24 README proof strip — corrected 2026-12-02, fix-audit-3 Lane F, audit-redo finding 1F-F24; re-run 2026-11-30 at `2675504a` on the internal VM, 412 smoke + 28 register-links, 0 fail, Node v22.23.4); the H7 92/92 figure inside that document is the older recorded baseline. This does not verify on-device Android derivation.
- [External tools](EXTERNAL-TOOLS.md) — `DOCUMENTED_NOT_TESTED`: evaluated external repositories and packages for building with Bawa.
- [Tools](TOOLS.md) — persistent installs on the development VM (mmdc / Mermaid CLI path, install and verify commands); never install tools under `/tmp`.
- [UI/UX catalogue](UI-UX-CATALOGUE.md) — `DOCUMENTED_NOT_TESTED`: design reference and the route into `docs/ui-ux-assets/`.
- [UI template registry](UI-TEMPLATE-REGISTRY.yaml) — `DOCUMENTED_NOT_TESTED`: template metadata.
- [Inventory](inventory.md) — `DOCUMENTED_NOT_TESTED`: who owns each doc and how fresh it is.
- [Preview screenshots](preview/README.md) — `DOCUMENTED_NOT_TESTED`: index of the 47 preview PNGs used by the guides and the marketing programme.
- [Review rules](review-rules.md) — `DOCUMENTED_NOT_TESTED`: per-path rules, severity taxonomy, review workflow.
- [Style guide](STYLE-GUIDE.md) — `DOCUMENTED_NOT_TESTED`: Bawa style guide (Google developer docs style, adapted to en-GB).
- [Vault design](vault-design.md) — `DOCUMENTED_NOT_TESTED`: vault envelope, backup/migration, error table, KDF evaluation.
- [Wallet reference map](wallet-reference-map.md) — `DOCUMENTED_NOT_TESTED`: panel-rebuild research report, transcribed with repo-verified facts.
- [Reference implementation](IMPLEMENTATION.md) — `DOCUMENTED_NOT_TESTED`: the small, security-conscious reference implementation for one-time creation and watch-only derivation.
- [Rename map](RENAME-MAP.md) — `DOCUMENTED_NOT_TESTED`: rename map (env/file renames).
- [Tutorial template](templates/tutorial.md) — `DOCUMENTED_NOT_TESTED`: tutorial template (evidence label, verified-at-commit, security note).
- [How-to template](templates/how-to.md) — `DOCUMENTED_NOT_TESTED`: how-to template (evidence label, verified-at-commit, security note).
- [Reference template](templates/reference.md) — `DOCUMENTED_NOT_TESTED`: reference template (evidence label, verified-at-commit, security note).
- [Explanation template](templates/explanation.md) — `DOCUMENTED_NOT_TESTED`: explanation template (evidence label, verified-at-commit, security note).

## Explanation — concepts, context, reasons

- [Doc 13, Wallet App Architecture](13-wallet-app-architecture/README.md), `DOCUMENTED_NOT_TESTED`.
- [Doc 15, Threat Model & Theft Prevention](15-threat-model-and-theft-prevention/README.md), `DOCUMENTED_NOT_TESTED`.
- [Doc 16, Security Decision Guide](16-security-decision-guide/README.md), `DOCUMENTED_NOT_TESTED`.
- [Mainnet](mainnet/MAINNET-GUIDE.md) — `DOCUMENTED_NOT_TESTED`: activation is `EXTERNALLY_DEPENDENT`; §5 SHA staleness is RESOLVED (M-33, 2026-11-10; T07 re-verification note 2026-11-12).
- [Mainnet guards](mainnet/MAINNET-GUARDS.md) — `DOCUMENTED_NOT_TESTED`: gate mainnet test work (T25) so temporary unfunded credentials can never leak.
- [Mainnet signing](mainnet/MAINNET-SIGNING.md) — `DOCUMENTED_NOT_TESTED`: local-only signing of T33 unsigned transactions (T35), 11-check preflight; no broadcast capability.
- [Mainnet unsigned transactions](mainnet/MAINNET-UNSIGNED-TX.md) — `DOCUMENTED_NOT_TESTED`: offline unsigned native-asset transactions (T33), public inputs only.
- [Mainnet vectors](mainnet/MAINNET-VECTORS.md) — `DOCUMENTED_NOT_TESTED`: pinned mainnet derivation vectors; published test fixtures, never fund.
- [M-35 rehearsal procedure](mainnet/M35-REHEARSAL-PROCEDURE.md) — `DOCUMENTED_NOT_TESTED`: draft procedure, DO NOT EXECUTE — funding declined, addresses retired.
- [Capability map](CAPABILITY-MAP.md) — `DOCUMENTED_NOT_TESTED`: what is implemented, implemented-and-tested, documented-but-needs-AI, needs-external, or not implemented.
- [Mainnet gap assessment](archive/mainnet-gap-assessment.md) — `DOCUMENTED_NOT_TESTED`: honest mainnet readiness per chain; all four chains NOT ready. (Superseded in part 2026-11-29: the first live mainnet send ran on OP Mainnet, so the assessment's "M-35 remains OPEN" line is stale — see `CAPABILITY-MAP.md` §8–§9.)
- [Archive](archive/README.md) — `DOCUMENTED_NOT_TESTED`: frozen 2026-11-20 evidence map; the archive holds the 2026-11-20 programme reports, lane evidence, diagrams and web-verification records, reached through this index and the sub-indexes below.
- [Archive, lane F layout evidence](archive/lane-f-layout-evidence-2026-11-20/README.md), `DOCUMENTED_NOT_TESTED`: archived lane F layout evidence index (2026-11-20).
- [Archive, web verification](archive/web-verification-2026-11-20/README.md), `DOCUMENTED_NOT_TESTED`: archived web verification index — frozen 2026-11-20 evidence.
- [Architecture](../ARCHITECTURE.md) — `DOCUMENTED_NOT_TESTED`: code map, invariants, and boundaries.
- [Architecture decisions](adr/README.md) — `DOCUMENTED_NOT_TESTED`: numbered decision records (ADRs).
- [ADR-0001, Wallet Core pin](adr/0001-wallet-core-pin.md), engine pin 4.9.3.
- [ADR-0002, AI Wallet Builder](adr/0002-ai-wallet-builder.md), Bawa as AI Wallet Builder (owner pivot 2026-11-10).
- [ADR-0003, Mainnet-first](adr/0003-mainnet-first.md), mainnet-first direction (owner order 2026-11-14).
- [ADR-0004, Monorepo by deployable](adr/0004-monorepo-by-deployable.md), single repository organised by deployable.
- [ADR-0005, Adopted libraries](adr/0005-adopted-libraries.md), adopted libraries for the guide and tools.
- [ADR-0006, Use-case split](adr/0006-use-case-split.md), split the guide into numbered use-case sections.
- [ADR-0007, Price feed provider](adr/0007-price-feed-provider.md), CoinGecko keyless price feed provider.
- [ADR-0008, ECDSA residual risk](adr/0008-ecdsa-residual-risk.md), ECDSA residual-risk acceptance; review date 2027-05-20.
- [ADR-0009, fetchjson no-retry](adr/0009-fetchjson-no-retry.md), single-attempt transport.
- [ADR-0010, Guide scope extension](adr/0010-guide-scope-extension.md), guide scope extension beyond ten sections; supersedes ADR-0006's ten-section scope.
- [ADR-0011, E2E root-base build](adr/0011-e2e-root-base-build.md), E2E root-base build.
- [How Bawa works](HOW-IT-WORKS.md) — how the repository works, how it starts, and what it can do; three Mermaid diagrams with every box traced to a real file.
- [Decisions](DECISIONS.md) — owner-delegated decisions register (ECDSA, confirmation policy, merges).
- [UI/UX Fixes programme](UI-UX-FIXES-PROGRAMME.md) — programme record: 21 items, merged into `panel-rebuild/token-gaps` (merge commit `4eb0242`).
- [UI/UX Round 2 programme](UI-UX-ROUND2-PROGRAMME.md) — programme record: 10 items, merged into `panel-rebuild/token-gaps` (merge commit `6147b74`).
- [Reverify + Professional Polish programme](REVERIFY-PROGRAMME.md) — programme record: 5 lanes, merged into `panel-rebuild/token-gaps`.
- [Reverify checklist](REVERIFY-CHECKLIST.md) — every owner order from 2026-11-22 through 2026-11-23 ~18:14 IST, with a verdict and evidence per order.
- [Marketing Fix + Found-Bugs programme](MARKETING-FIX-PROGRAMME.md) — programme record: first-impression defects, found bugs, value proposition, README rewrite, architecture diagrams, branch cleanup, QR templates, browser-first re-verification; merged into `panel-rebuild/token-gaps` (merge commit `571f0fb`).
- [Fix-All programme](FIX-ALL-PROGRAMME.md) — programme record: 10 lanes, branches under 4, file renames, 980 px breakpoint, docs to the new state; merged into `panel-rebuild/token-gaps` (merge commit `7c98420`).
- [README Marketing programme](README-MARKETING-PROGRAMME.md) — programme record: Showcase grid, Create-your-own block, marketing gaps; 7 of 10 landed, 3 blocked items later landed via the expansion programme; merged into `panel-rebuild/token-gaps` (commit `f065128`).
- [BSC Send Fix](BSC-SEND-FIX.md) — fix record: generalised EVM signer to chainId 56; merged into `panel-rebuild/token-gaps` (commit `31012a6`).
- [Token Everywhere programme](TOKEN-EVERYWHERE-PROGRAMME.md) — programme record: Add Token by ticker, verified marks, token send/receive, full names, QR card; merged into `panel-rebuild/token-gaps` (commit `047232e`).
- [Devnet Send Crash Fix](DEVNET-SEND-CRASH-FIX.md) — fix record: picker offers only devnet chains in devnet mode; merged into `panel-rebuild/token-gaps` (commit `89a5804`).
- [Scan QR Fix](SCAN-QR-FIX.md) — fix record: bare-address scan advances and prefills; merged into `panel-rebuild/token-gaps` (merge commit `2e8f128`).
- [Expansion programme](EXPANSION-PROGRAMME.md) — programme record: diagrams redrawn, captcha merge + FuckCaptcha import onto `main`, Solana sending, 22 → 84 chains, cold-load −43%; merged into `token-gaps` (commit `6c93e66`); `main` `7f9d364`.
- [Token Verify programme](TOKEN-VERIFY-PROGRAMME.md) — programme record: token verification by contract address, new-chains bug hunt, bundle gate kept, npm audit 9 → 0, all 28 icon-less chains get real icons; merged into `token-gaps` (commit `7f12de4`).
- [Finish the Product programme](FINISH-PRODUCT-PROGRAMME.md) — programme record: merged into `panel-rebuild/token-gaps` (merge commit `8191b2c`).
- [Send flow](SEND-FLOW.md) — fix-programme reference: the pre-fix send flow at `c631f65`; fix lanes recorded in DECISIONS §59–§60.
- [Send-fix repo research](SENDFIX-REPO-RESEARCH.md) — research only: reference wallets for Send, fees and camera scan (Lane E); nothing copied.
- [Custody](custody.md) — custody guarantees/non-guarantees, unlock behaviour, test identities.

## The builder

- Registries — `IMPLEMENTED_AND_VERIFIED` (the 10/10 claim was withdrawn 2026-11-26 and re-earned 2026-11-27): [profiles](../registry/profiles.json) (12 profiles), [capabilities](../registry/capabilities.json), [engines](../registry/engines.json) and [UI](../registry/ui.json). `node scripts/validate-registry.mjs` exits 0 with 0 errors on this tree — the validator was upgraded to the v4 model on 2026-11-27 (version check 4, the 95-chain `chainSupport` vocabulary from the schema, the v4 profiles rule for the 73 expansion chains). Note: `chainSupport.history` I&V is 18 in the registry, while `chains.ts` history covers 26 — the registry lags the app on the nine Phase 1A chains (verified first-hand at `2675504a`: 18 chains, including Gnosis; that figure is the dated 2026-11-30 record). (Correction 2026-12-01, Phase 4 Lane 4E.) (Correction 2026-12-01, Lane C docs refresh: the registry has since been regenerated — `chainSupport.history` I&V is now 26, matching `chains.ts`; the lag is closed.) (Correction 2026-12-02, fix-audit-3 Lane D: the 27 figure included Base, which `chains.ts` never verified — Base is blocked, not verified.) (Correction 2026-12-10, Lane D3: history is now 30 in both the registry and `chains.ts`; the 27-figure note above is itself stale — Base history was verified 2026-12-04 via Ankr.) The 149-error state (13-chain universe, v3 version check, history lag 10 vs 17) is recorded in the git history.
- Price feed: CoinGecko, see ADR-0007 (`docs/adr/0007-price-feed-provider.md`).
- [Schema validation](../scripts/validate-registry.mjs) — `IMPLEMENTED_AND_VERIFIED`: validation entry point for `registry/schemas/`. Exits 0 with 0 errors on this tree (validator upgraded to the v4 model, 2026-11-27).
- [AI request routing](../ai/request-routing.md) — `DOCUMENTED_NOT_TESTED`: routing guidance and the route into prompts in `ai/`.
- [Capability detection](../ai/detect-capabilities.mjs) — `IMPLEMENTED_AND_VERIFIED` for reporting: executed in Phases 3 and 8 and its output checked against the registries and starters.
- [UI candidates](../research/ui-candidates.md) — `PROPOSED`: candidate research, not implementation evidence.
- [Web template upstream](../templates/web/UPSTREAM.md) — `DOCUMENTED_NOT_TESTED`: upstream provenance.
- [Android template upstream](../templates/android/UPSTREAM.md) — `DOCUMENTED_NOT_TESTED`: upstream provenance.
- [Web starter](../apps/web/README.md) — `IMPLEMENTED_AND_VERIFIED`: `apps/web/` — build passes and engine smoke is 429 ok + 28 PASS register-links (457 checks; re-run 2026-12-04 at main `a3a9a246`, docs-refresh-2 — still 429 + 28; was re-run 2026-12-03 on the merged fix-audit-3 tree, tip `9a8c5477`; was re-run 2026-12-02 on the fix-audit-3 Lane E tree, base `4f9b33d9`; was re-run 2026-12-02 at `0a1963f2`), and web vitest at `2675504a` (2026-11-30, internal VM, Node v22.23.4): 137 files, 3,728 passed + 5 skipped, with 32 timeout failures that are proven sandbox environment artefacts (the same files fail 42 tests on the pristine reference tip `9ff381eb` in the same sandbox; zero AssertionErrors — see `docs/DECISIONS.md` §74). The earlier loud-stone pass was 130 files, 3,591 passed + 5 skipped, 0 failed, gates at `75429bb9`, 2026-11-29. Phase 11 (2026-12-01, merged main `41091d58`, `docs/DECISIONS.md` §81): 149 files, 3,960 passed + 5 skipped, 0 failed. UI/UX next-phase (2026-12-02, merged main `0a1963f2`, re-verified first-hand by fix-audit-2 Lane A on mild-elm): 163 files, 4,141 passed + 5 skipped, 0 failed (101.81 s); bundle 4,863,330 / 6,000,000 (`index-4DSoDyeg.js`). Fix-audit-3 (2026-12-02, fix-audit-3-b tip, fix-audit-3 Lane B): 164 files, 4,182 passed + 5 skipped, 0 failed (85.49 s); bundle 4,871,797 / 6,000,000 (`index-M2AvLWiE.js`; the entry was `index-Ch3DDkhk.js` at `f4abd00c` — same total; the live site serves `index-BNPSPtru.js`, gh-pages `ba312f8f`, main `4f9b33d9`, until the fix-audit-3 merge is republished). Fix-remainders (2026-12-04, main `d436dfe3`, CI run 47204035334 attempt 2): 172 files, 4,463 passed + 5 skipped, 0 failed; bundle 4,928,590 / 6,000,000 (`index-CIFdVPkO.js`; the live site serves `index-CIFdVPkO.js`, gh-pages `5e2b8499`, main `d436dfe3`, republished 2026-12-04). Final re-pin (2026-12-03, merged fix-audit-3 tip `9a8c5477`): 171 files, 4,393 passed + 5 skipped, 0 failed (90.43 s); bundle 4,908,031 / 6,000,000 (`index-DIBfX5lv.js`; the live site still serves `index-BNPSPtru.js`, gh-pages `ba312f8f`, main `4f9b33d9`, until the fix-audit-3 merge is republished). Follow-ups (2026-12-04, main `a3a9a246`): 178 files, 4,613 passed + 5 skipped, 0 failed (88.60 s); bundle 4,997,569 / 6,000,000 (`index-C9wBy08H.js`; the live site serves `index-C9wBy08H.js`, gh-pages `e6c59778`, main `a3a9a246`, republished 2026-12-04). BSC/Base finish (2026-12-04, main `cafe6cf0`): 180 files, 4,678 passed + 5 skipped, 0 failed; bundle 5,023,538 / 6,000,000 at the merge tip (`index-DzbtQvUh.js`) and 5,024,248 / 6,000,000 for the live republish build (`index-CUfsEb2B.js`; the live site serves `index-CUfsEb2B.js`, gh-pages `d83dc134`, main `cafe6cf0`, republished 2026-12-04). Registry regeneration + G-02 pre-send simulation (2026-12-05, main `1f8bcb64`): 184 files, 4,722 passed + 5 skipped, 0 failed; bundle 5,022,560 / 6,000,000 for the live republish build (`index-CePS6jUg.js`; the live site serves `index-CePS6jUg.js`, gh-pages `b3956e10`, main `1f8bcb64`, republished 2026-12-05). Unslop deep pass (2026-12-05, main `506b5d7f`): same 184 files, 4,722 passed + 5 skipped, 0 failed; bundle 5,022,698 / 6,000,000 for the live republish build (`index-BkxK6gTz.js`; the live site serves `index-BkxK6gTz.js`, gh-pages `6fdef28f`, main `506b5d7f`, republished 2026-12-05 — programme base state, UI + Docs 20h). Deep Audit 2 (2026-12-06, main `e3b89f10`): 185 files, 4,778 passed + 5 skipped, 0 failed; build total JS 5,049,194 / 6,000,000 (gate build, entry `index-DueOzV9_.js`); the live site serves `index-C4hFKQHl.js`, gh-pages `3c60b1af`, main `e3b89f10`, republished 2026-12-06. UI + Docs 20h programme (2026-12-06, main `28747a36`): 185 files, 4,756 passed, 0 failed; build total JS 5,033,129 / 6,000,000; the live site serves `index-C0LCg21p.js`. Deep Audit 2 follow-up + Welcome Tagline (2026-12-06, main `dd547199`): 187 files, 4,802 passed, 0 failed; build total JS 5,051,241 / 6,000,000; the live site serves `index-CXFPylbr.js`. Deep Audit 3 (2026-12-06, main `61e9479d`): 187 files, 4,817 passed, 0 failed; build total JS 5,052,755 / 6,000,000; the live site serves `index-Q8reKjeE.js`. Deep Audit 4 (2026-12-07, main `de0b2624`): 187 files, 4,822 passed + 5 skipped, 0 failed; build total JS 5,057,202 / 6,000,000; the live site serves `index-Dbthl1Mt.js`, gh-pages `f7ce5b30`. Receive-fit (2026-12-07, main `5937f5d4`): 187 files, 4,822 passed + 5 skipped, 0 failed; build total JS 5,073,206 / 6,000,000; the live site serves `index-BXoaQnSf.js`, gh-pages `ef0d8003`.
- [Android starter](../apps/android/README.md) — `IMPLEMENTED_AND_VERIFIED` for the starter build scope only: `apps/android/`, 381 `@Test` annotations counted across the Android tree (re-counted 2026-12-03 on the merged fix-audit-3 tree, 354 app + 27 core, 32 files; was 335 at the fix-audit-3-b tip, fix-audit-3 Lane B, 317 app + 18 core; was 321 at main `4f9b33d9`, fix-audit-3 Lane F, audit-redo finding 1G-F09 (306 app + 15 core, 321/321 ×2); was 318 at main `0a1963f2`, fix-audit-2 Lane A; was 295, verified 2026-12-01, main `4ad09ebf` — was 226 at survey follow-through Lane 4, 2026-11-29, `docs/DECISIONS.md` §75; 175 at `75429bb9`, bug-hunt fix-phase Lane D (docs); 148 at Step 6, `f0a85aa`, merged `5d0bdc0`, 2026-11-28 — was 77 at Step 4, 126 at Step 5); Steps 5–6 are done: live prices / balances / history + QR scanner (Step 5 lanes `5934887` / `66f1708` / `78d5475`) wired into the UI (Step 6), `ENGINE_BINDING_AVAILABLE` is `true`. The executed passing count IS established: 381 pass, 0 fail on `./gradlew :core:testDebugUnitTest :app:testDebugUnitTest` (re-executed 2026-12-03 on the merged fix-audit-3 tree,:app:testDebugUnitTest 354/354 +:core:testDebugUnitTest 27/27; was 335 pass, 0 fail, re-executed 2026-12-02 at the fix-audit-3-b tip, fix-audit-3 Lane B, testDebugUnitTest 317/317 + testReleaseUnitTest 317/317 + core testDebugUnitTest 18/18; was 321 pass, 0 fail, verified 2026-12-02 at main `4f9b33d9`, fix-audit-3 Lane F, on mild-elm; was 318 pass, 0 fail, verified 2026-12-02 at main `0a1963f2`, fix-audit-2 Lane A, on mild-elm; was 295 pass, 0 fail, verified 2026-12-01, main `4ad09ebf`, on mild-elm; was 226 pass, 0 fail on survey Lane 4 gates, 2026-11-29, on loud-stone — now stopped). (The earlier "57/57 pass by a clean Gradle run" figure, which appeared only in this index, was removed 2026-12-02, fix-audit-3 Lane F, audit-redo finding 1F-F22 — it is unsourced; the Gradle count at main `4f9b33d9` is 321/321 ×2.) The same figure is unsourced in `docs/android-evidence.md`. APK build and emulator install/launch; Add remains `UNVERIFIED`; on-device derivation execution is verified (bound in `:core`; the on-device fixture gate ran and PASSED, Phase 1C, emulator AVD p1c — see `docs/14`, DECISIONS §80, `docs/android-evidence.md`). (Corrected 2026-12-02, fix-audit-3 C-H04.)
- [Contracts](../packages/contracts/src/index.ts) — `IMPLEMENTED_AND_VERIFIED` for compilation: imported by `apps/web` and checked by the web typecheck and build. One consumer today (`apps/web`); see `ARCHITECTURE.md`.
- Scripts — `IMPLEMENTED_AND_VERIFIED` for the exercised workflow: [build](../scripts/build-platforms.mjs) and [wallet build](../scripts/build-wallet.mjs) (web 3/3, multi-chain 6/6 steps VERIFIED). The former `setup` and `run-test-suites` convenience wrappers were removed 2026-12-02 (Lane I); CI runs the web and Android suites as separate jobs.
- [Registry tests](../tests/registry.test.mjs) — `IMPLEMENTED_AND_VERIFIED` (the 10/10 claim was withdrawn 2026-11-26 and re-earned 2026-11-27): 31/31 pass on the internal VM (Node 22.23.4, re-run 2026-11-30 at `2675504a`; was 29/29 on loud-stone, 2026-11-27, re-run 29/29 by docs-currency Lane B, 2026-11-28). The two stale v2 tests were corrected to the v4 rule (version 4, the 95-chain `chainSupport` vocabulary, the v4 profiles rule).
- [Negative-input tests](../tests/negative-inputs.test.mjs) — `IMPLEMENTED_AND_VERIFIED`: 36/36.
- [Chain-fixture tests](../tests/chain-fixtures.test.mjs) — `IMPLEMENTED_AND_VERIFIED`: 8 tests, run first-hand (part of the 17 pass / 0 fail / 1 skipped Phase 9 run).
- [Failure-mode tests](../tests/failure-modes.test.mjs) — `IMPLEMENTED_AND_VERIFIED`: 10 test declarations; the suite passed in the 2026-11-20 phase9 run (157/158 pass overall; the single failure was in stale-data, not here).
- [Stale-data tests](../tests/stale-data.test.mjs) — `IMPLEMENTED_AND_VERIFIED`: 7/7 pass, re-run first-hand 2026-12-02 at main `0a1963f2` (fix-audit-2 Lane A). The 2026-11-20 phase9 `FAIL` (6 passed, 1 failed) is superseded: the failing assertion was fixed at commit `9f06e414` (M-31 CLOSED) and the suite passes on this tree; `phase9-tests` also passes in the 2026-12-02 quality-gates run.
- [Clean-checkout tests](../tests/clean-checkout.test.mjs) — `IMPLEMENTED_AND_VERIFIED`: 3/3.

## Evidence and gates

- [Testing guide](TESTING.md) — `DOCUMENTED_NOT_TESTED`: test commands and scope; use the named results rather than assuming blanket coverage.
- [Sample requests](sample-requests.md) — `IMPLEMENTED_AND_VERIFIED` for sample request 1 (Create a Web wallet: 3/3 steps VERIFIED) and sample request 3 (Create a multi-chain wallet: 6/6 steps VERIFIED). Sample request 2 (Create an Android wallet) is rejected by the planner (`create: NOT_SUPPORTED` \u2014 the Android starter cannot create a wallet on-device); the starter is scaffolded explicitly with `node scripts/generate-project.mjs android-wallet`. Exercise dates are not stated in this index.
- [Android evidence](android-evidence.md) — `IMPLEMENTED_AND_VERIFIED` for install/launch only: 381 `@Test` annotations counted (re-counted and re-executed 2026-12-03 on the merged fix-audit-3 tree, 354 app + 27 core; was 335 at the fix-audit-3-b tip, fix-audit-3 Lane B, 317 app + 18 core; was 318 at main `0a1963f2`, fix-audit-2 Lane A — 303 app + 15 core; was 295, verified 2026-12-01, main `4ad09ebf` — was 226 at survey follow-through Lane 4, 2026-11-29, `docs/DECISIONS.md` §75; 175 at `75429bb9`; 148 at Step 6, `f0a85aa`, merged `5d0bdc0`, 2026-11-28); executed passing 381 pass, 0 fail (re-executed 2026-12-03 on the merged fix-audit-3 tree,:app:testDebugUnitTest 354/354 +:core:testDebugUnitTest 27/27; was 335 pass, 0 fail, re-executed 2026-12-02 at the fix-audit-3-b tip, fix-audit-3 Lane B, testDebugUnitTest 317/317 + testReleaseUnitTest 317/317 + core testDebugUnitTest 18/18; was 318 pass, 0 fail, verified 2026-12-02 at main `0a1963f2`, fix-audit-2 Lane A; was 295 pass, 0 fail, verified 2026-12-01, main `4ad09ebf`); APK and emulator install/launch only; the Add path is `UNVERIFIED`; on-device fixture gate ran and PASSED (Phase 1C, emulator AVD p1c); camera check never run. (Corrected 2026-12-02, fix-audit-3 C-H04.)
- [Accessibility review](accessibility-review.md) — `DOCUMENTED_NOT_TESTED`: review material; GUI verification remains outstanding.
- [Security release gates](SECURITY-RELEASE-GATES.md) — `DOCUMENTED_NOT_TESTED`: independent review and release gates are not cleared by local test results.
- [Registry maintenance](registry-maintenance.md) — `DOCUMENTED_NOT_TESTED`: registry update guidance.
- [Security guidance](SECURITY.md) — `DOCUMENTED_NOT_TESTED`: security documentation, not independent approval.
- [Quality gates](../scripts/quality-gates.mjs) — `FAIL` on the 2026-12-02 run on this tree (`--skip-android`, fix-audit-2 Lane A): 2 gates failed — `root-suite` (the `android-registry` `--check` leg: the registry export was stamp-stale after the UI-programme merges; regenerated stamp-only in this lane, 18/18 green on re-run) and `web-tests` (1 flake in `lane-a-derivation.test.ts`, 13/13 green on direct re-run); `phase9-tests` PASS (stale-data 7/7) and `secret-scan` PASS; 4 skipped (android-tests, audit-pip, sast-bandit, sast-ruff). The 2026-11-20 `FAIL` (also 2 gates — `phase9-tests` and `secret-scan`) is superseded: both of those gates now pass. The earlier 11/11 and 13/13 figures are earlier runs, not this tree's current result; not mainnet or independent-review clearance.
- [Handoff](archive/handoff-2026-11-10.md) — `DOCUMENTED_NOT_TESTED`: handover record and unresolved work.
- [Launch checklist](launch-checklist.md) — `DOCUMENTED_NOT_TESTED`: pre-B-1 checklist.
- [Release procedure](release-procedure.md) — `DOCUMENTED_NOT_TESTED`: tagged baseline + rollback (full ceremony deferred).
- [Gap analysis](GAP-ANALYSIS.md) — `DOCUMENTED_NOT_TESTED`: what the wallet still lacks, which public repositories solve each gap (stars and licences checked live 2026-11-23), and where the fix belongs in the guide (Lane E, Deep Audit + Devnet E2E programme, 2026-11-23; gaps 21+ added by the coordinator from Lane B findings).
- [Security audit toolchain](SECURITY-AUDIT-TOOLCHAIN.md) — `DOCUMENTED_NOT_TESTED`: audit toolchain (§6: ecdsa adjudication).
- [Watch-only pin history](evidence/05-watch-only-pin-history.md) — `DOCUMENTED_NOT_TESTED`: evidence record: watch-only pin history.
- [Agents-table history](evidence/agents-table-history.md) — `DOCUMENTED_NOT_TESTED`: evidence record: agents-table history.
- [Bundle sonda](BUNDLE-SONDA.md) — `DOCUMENTED_NOT_TESTED`: bundle analysis snapshot (2026-11-29, base 6d60fb53); dated figures, not current.
- [Caching pattern](CACHING-PATTERN.md) — `DOCUMENTED_NOT_TESTED`: caching pattern: history/token-balances/hero-total caches + service worker.
- [VeloraDEX quote](VELORADEX-QUOTE.md) — `DOCUMENTED_NOT_TESTED`: VeloraDEX quote record (2026-11-29); Velora is wired into the swap UI.
- [External-tools research notes](EXTERNAL-TOOLS-RESEARCH-NOTES.md) — `DOCUMENTED_NOT_TESTED`: lane D4 research notes: verification method and raw evidence locations.
- [UI/UX reference research](UI-UX-REFERENCE-RESEARCH.md) — `DOCUMENTED_NOT_TESTED`: historical layout-page UI/UX research (2026-11-18, panel-rebuild/ui-ux).
- [M9 not built](M9-NOT-BUILT.md) — `DOCUMENTED_NOT_TESTED`: dated M9 record: okx-dex-market NOT-BUILT (live probes 402/401).
- [Value proposition](VALUE-PROPOSITION.md) — `DOCUMENTED_NOT_TESTED`: README-rewrite wording (marketing-fix Lane 3), claims checked against the build.

## Open items

- [Independent review, M-31/M-15](SECURITY-RELEASE-GATES.md), `CLOSED`: owner accepted Sol's fresh-context re-audit (R02) on 2026-11-13 in place of the Astra audit the rows name. Closure covers the review gate only; it does not authorise funding, rehearsal, or any real-funds use.
- [M-35 execution](AI-WALLET-BUILDER-IMPLEMENTATION-PLAN.md) — `CLOSED`: owner declined funding on 2026-11-13. The four rehearsal addresses are retired and must never be funded; the isolated credentials were destroyed. The execution path is closed. M-35-as-rehearsal stays closed; the wallet's EVM execution path is live since the first mainnet send 2026-11-29 (see `CAPABILITY-MAP.md` §8–§9).
- [M-39 GUI test](AI-WALLET-BUILDER-IMPLEMENTATION-PLAN.md) — `UNVERIFIED`: GUI verification remains outstanding.
- [Mainnet activation](mainnet/MAINNET-GUIDE.md) — `EXTERNALLY_DEPENDENT`: activation remains gated.
- [On-device Android derivation](android-evidence.md) — `EXTERNALLY_DEPENDENT`: Step 3 done (`e20cee6`), Step 4 done (`f9f312b`, 2026-11-28 — Trust Wallet Core 4.8.4 AAR built from source, `:core` wired in, `ENGINE_BINDING_AVAILABLE` is `true`); on-device derivation execution: fixture gate PASSED on emulator AVD p1c (Phase 1C, 2026-12-01); it has not run on physical hardware.
- [R-01 invalid-point validation](archive/handoff-2026-11-10.md) — `RESOLVED`: implemented in the shared validator (`tools/hdwallet-gen/extended-key.js`, bad-point rejection) and mirrored in `apps/web/src/engine/boundary.ts` (R-01). The earlier OPEN note in this index was stale.
- [Android Add path](android-evidence.md) — `UNVERIFIED`: APK installation and launch do not verify Add.

The registry covers 95 chains: btc, eth, trx, ton, sol, bsc, matic, arb, op, base, avax, ltc, doge, gnosis, celo, linea, mantle, scroll, opbnb, metis, aurora, fantom, zksync, cronos, kava, filecoin, zora, mode, fraxtal, berachain, sei, arbnova, worldchain, manta, unichain, ink, abstract, soneium, apechain, sonic, hyperevm, monad, ronin, immutable, fuse, velas, syscoin, theta, iotex, xlayer, boba, taiko, astar, telos, conflux, core, songbird, rootstock, pulsechain, xdc, chiliz, etc, flare, zetachain, hemi, bob, flowevm, cosmos, osmosis, xrp, stellar, polkadot, near, aptos, tezos, algorand, hedera, injective, celestia, dydx, seicosmos, axelar, noble, juno, cardano, kaspa, starknet, sui, provenance, hyperliquid, pharos, plasma, stable, arc, robinhood. Chain-level IMPLEMENTED_AND_VERIFIED means verified in at least one explicitly identified profile. Network operations are verified for btc, eth, trx, ton only. The 73 additional chains are scoped to the multichain-extended-wallet profile. The registry grew from 13 chains (merged into adopt-proper from panel-rebuild/multichain-create) to 87 on panel-rebuild/token-gaps, then to 95 with eight further chains (Sui, Provenance, Hyperliquid, Pharos, Plasma, Stable, Arc, Robinhood): 22 curated + 73 expansion, including the 3 OKX-reference chains (Cardano, Starknet, Kaspa).

## Project structure

Verified against main `5937f5d4` (2026-12-07, receive-fit merge; was `5752aa86`, 2026-12-05, docs-restructure; was `1f8bcb64`, 2026-12-05, docs-refresh-3; was `cafe6cf0`, 2026-12-04, docs-refresh-2 rebase; was `a3a9a246`, 2026-12-04, docs-refresh-2; was `d436dfe3`, 2026-12-04, fix-remainders R1-pins lane; was the fix-audit-3 merge, 2026-12-03; was `main` at `4f9b33d9`, re-counted 2026-12-02, fix-audit-3 Lane F, audit-redo finding 1F-F20; was `92f92909`, 2026-12-01, round-4 pass).
Counts are tracked files (`git ls-files`).

```text
bawa/
  README.md, WALLET_BUILDER.md, ARCHITECTURE.md, CONSTRAINTS.md,
  AGENTS.md, CLAUDE.md, NAMING-MAP.md, SECURITY.md, CHANGELOG.md, CONTRIBUTING.md,
  DEVNET-ISSUES.md, PERF.md,
  NOV18-TRUTH-REPRODUCIBILITY-EVIDENCE.md,
  NOV18-WALLET-GENERATION-SDK-PICK.md, NOV18-WALLET-PANEL-RESEARCH.md
    Root docs: the front door, the builder entry point, the code map and
    invariants, the test/quality floor, repo instructions, naming
    decisions, security posture, history, contribution guide; plus the
    devnet issues log and performance records, and
    the dated 2026-11-18 research reports.
  apps/
    web/            (521 files) The wallet web app: React 19 + TypeScript
                    + Vite + vitest. Entry `src/main.tsx`; `src/app`
                    (routing, shell), `src/screens` (95 files: 39 screen
                    components + 46 test files + 10 shared screen pieces
                    — hooks, caches, route preload), `src/state` (wallet context; the refresh lives
                    in wallet-context), `src/wallet` (178 files: 67
                    top-level modules + 16 adapter files + 92 test files
                    + 3 other files — two READMEs and the clear-signing
                    snapshot — chains, vault,
                    adapters, send, prices, tokens), `src/engine`
                    (address codecs, boundary,
                    confirmation policy), `src/ui` (components, styles),
                    `src/assets` (chain/token icons), `e2e/` (22
                    files: 19 Playwright specs, plus helpers, manifest and png-decode),
                    `scripts/` (wasm copy,
                    palette audit, chains generation).
    android/        (194 files) The Android starter (Kotlin): app, core
                    (derivation/confirmation policy, key validation, the
                    Trust Wallet Core 4.8.4 AAR binding), data layer
                    over the Step 1 JSON export, ui screens and ViewModel.
  docs/             (307 files) The guide and programme records, in
                    Diátaxis order (see the sections above): numbered
                    docs 01-16, platform guides, reference, evidence,
                    archive. The single entry point is this index. (Was
                    304 at `5937f5d4` — the three new files joined on
                    this branch: [`WALLET-INVENTORY.md`](WALLET-INVENTORY.md),
                    [`WALLET-UI-TEMPLATES.md`](WALLET-UI-TEMPLATES.md), [`FREE-INFRASTRUCTURE.md`](FREE-INFRASTRUCTURE.md).
                    The `src/screens` 47 and `src/wallet` 175 figures
                    the inventory lane found here were stale counts from
                    `5752aa86`; the rewrite lanes had already corrected
                    them to 95 and 178, and this lane adds the breakdown
                    above: `src/screens` is 95 tracked files — 39
                    screen components, 46 test files, 10 shared screen
                    pieces — and `src/wallet` is 178 tracked files — 67
                    top-level modules, 16 adapter files, 92 test files,
                    3 other files. Counts re-verified first-hand
                    2026-12-07 on this branch, `git ls-files`.)
  registry/         (11 files) Machine-readable registries: 6 JSON
                    (`capabilities`, `chains`, `engines`, `profiles`,
                    `tokens`, `ui`) + 4 schemas (`chains`, `profile`,
                    `registry`, `tokens`) + `AGENTS.md`.
  packages/
    contracts/      The `@bawa/contracts` package (package + index).
  scripts/          (26 files) Builder and gate scripts (`.mjs`):
                    `build-wallet`, `generate-project`, `plan-build`,
                    `classify-request`, `quality-gates`, `gate-verdict`,
                    `secret-scan`, `check-wallet-cycles`,
                    `check-lockfiles`, `check-pinned-dependencies`,
                    `validate-registry`, `check-live-prices`,
                    `build-platforms`, plus
                    `crypto-architecture` and `build-wallet` /
                    `plan-build` test files, and `generate-templates/`.
  tools/            (20 files) Python CLIs (`bawa_cli`, `make_wallet`,
                    `decrypt_seed`, `check-links`) and Node tools:
                    `hdwallet-gen/` (Trust Wallet Core derivation),
                    `mainnet-fees/`, `mainnet-guards/`,
                    `mainnet-signing/`, `mainnet-tx/`.
  tests/            (41 files) Node `.mjs` suites run by
                    `scripts/quality-gates.mjs`: registry, derivation
                    vectors, mainnet guards/fees/signing, failure modes,
                    lockfiles, secret scan, gate verdicts.
  test/             (14 files) The older Python + JS smoke suite
                    (`test_*.py`, `smoke.test.js`,
                    `register-links.test.js`, `differential_test.py`,
                    `fixture-oracle.py`): run by CI `python-tests` and
                    by the root `npm test` (via `tools/hdwallet-gen`).
                    `test/` and `tests/` are different runners; merging
                    them is a runner-consolidation decision, not a
                    rename (Lane E, 2026-11-23).
  ai/               (27 files) Builder capability detection and
                    profiles for the AI Wallet Builder.
  .github/workflows/ `ci.yml` (8 jobs: node-tests, root-tests,
                    python-tests, secret-scan, docs-checks, web, e2e,
                    floor-guard) and `security-audit.yml`. (Corrected
                    2026-12-02, fix-audit-3 Lane F, audit-redo finding
                    1F-F21; was 6 jobs — root-tests and secret-scan
                    were omitted from the list.)
```

Naming: source files are kebab-case throughout `apps/web/src`
(`wallet-context.tsx`, not `walletContext.tsx` — kebab-case throughout; the former `secret-handoff.ts` example was deleted by fix-all Lane H, so it no longer exists. Corrected 2026-12-02, fix-audit-3 Lane F, audit-redo finding 1F-F23.) The Android tree keeps Java/Kotlin PascalCase by
convention. Deliberate near-duplicate names are recorded in
[NAMING-MAP.md](../NAMING-MAP.md) (for example the
`confirmation-policy.md` spec beside `confirmation-policy.ts`).
