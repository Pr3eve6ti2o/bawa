# Docs inventory

One home per fact. This file is the inventory of `docs/`: 66 Markdown
files before Lane P5, 78 with Lane P5's 10 new files (ADR-0009 and
the 9 process docs below) plus Lane P2's 2 new files (vault-design, custody), 106 after the repo-study merge into adopt-proper (2026-11-22) adds 36 adopt-proper-side docs: ADRs 0007–0008, DECISIONS.md, RENAME-MAP.md, SECURITY-RELEASE-GATES.md and 31 archive files — and drops 8 rows whose files moved into `docs/archive/` (7) or were renamed (lowercase `security-release-gates.md` → uppercase), 107 after the layout-rebuild merge (2026-11-22) adds ADR-0010 (renumbered from 0009), 110 after the reverify-pro Lane 3 pass (2026-11-23) adds the 3 programme/how-to docs below (CREATE-EXAMPLE-WALLET, UI-UX-FIXES-PROGRAMME, UI-UX-ROUND2-PROGRAMME), 112 after the reverify-pro merge-lane pass (2026-11-23) adds the 2 reverify docs below (REVERIFY-PROGRAMME, REVERIFY-CHECKLIST). 129 after the guide-update pass (2026-11-26) adds the 17 rows below (the 16 files the drift check was failing on, plus the new docs/DESIGN-SYSTEM.md). 130 after the M9 note (2026-11-28) adds docs/M9-NOT-BUILT.md below. 131 after the Lane D fix (2026-11-29) adds docs/TOOLS.md below. 133 after the held-items Lane 1 fix (2026-11-29) adds docs/SEND-FLOW.md and docs/SENDFIX-REPO-RESEARCH.md below. 139 after the bughunt fix-phase Lane D (docs) (2026-11-29) adds the 6 rows below (DOCUMENTATION.md, STYLE-GUIDE.md, the 4 templates). 146 after the Phase 4 Lane 4E docs fix (2026-12-01) adds the 7 rows below (BUNDLE-SONDA.md, SECURITY-RESEARCH.md, CACHING-PATTERN.md, VELORADEX-QUOTE.md, SURVEY-L1-REGISTRY-REPORT.md, evidence/05-watch-only-pin-history.md, evidence/agents-table-history.md) and moves 27 live docs out of the Archive section. 148 after the fix-audit-2 Lane B fix (2026-12-02) adds the 2 rows below (CREDITS.md, DEVELOPMENT-TIMELINE.md). 223 after the fix-audit-3 Lane C fix (2026-12-02) adds the 75 missing archive rows below (audit-redo L-12: the Archive section listed 31 of 106 archive files). 226 after the follow-ups fix (2026-12-04) adds the 3 rows below (docs/archive/web-verification-2026-11-20/README.md, docs/archive/lane-d-diagrams-2026-11-20/AMENDMENT-2026-12-02.md, docs/preview/README.md). 231 after the docs-refresh-2 pass (2026-12-04) adds the 5 rows below (docs/archive/README.md and the 4 lane-D diagram SVG renders). 231 after the docs-refresh-2 rebase onto main cafe6cf0 (2026-12-04) — no rows added or removed (drift check: 152 docs Markdown files on disk, 152 listed); 25 row dates re-measured to 2026-12-04. 231 after the docs-refresh-3 pass (2026-12-05) — no rows added or removed (drift check: 152 docs Markdown files on disk, 152 listed); 26 row dates re-measured to 2026-12-05 for the files this pass touched. 231 after the docs-restructure pass (2026-12-05) — no rows added or removed (drift check: 152 docs Markdown files on disk, 152 listed); 5 stale row dates re-measured to 2026-12-05, purpose notes added to the 59 empty rows, and 3 row dates re-measured to 2026-12-05 for the files this pass touched (README, preview/README, GLOSSARY). 232 after the UI + Docs 20h programme Lane D (docs) (2026-12-05) adds docs/FREE-PAID-GUIDE.md below; the docs/02 and docs/12 row notes are updated to record the Lane D edit (the Phase 3 "do not edit" note referred to a Phase 3 lane, now over). 232 after the docs-rewrite Lane W1 (2026-12-07) — no rows added or removed (drift check: 153 docs Markdown files on disk, 153 listed); 33 row dates re-measured to 2026-12-07 for the files this lane touched. 235 after the docs-rewrite Lane F gate fix (2026-12-07) adds the 3 rows below (WALLET-INVENTORY.md, WALLET-UI-TEMPLATES.md, FREE-INFRASTRUCTURE.md) (drift check: 156 docs Markdown files on disk, 156 listed). 236 after the templates-android programme (2026-12-07) adds the 1 row below (WALLET-UI-TEMPLATES-ANDROID.md) (drift check: 144 docs Markdown files on disk, 144 listed). 307 after the templates-screenshots pass (2026-12-07) adds the 71 rows below (template screenshots in docs/wallet-ui-templates/screenshots/). 308 after the DefiLlama guide pass (2026-12-08) adds the 1 row below (docs/DEFILLAMA.md) (drift check: 145 docs Markdown files on disk, 145 listed). 309 after the wallet-build-skill pass (2026-12-08) adds the 1 row below (docs/WALLET-BUILD-SKILL.md) (drift check: 146 docs Markdown files on disk, 146 listed). Who owns each doc and how fresh it is. A doc without an owner here defaults to the repository owner
(**Pr3eve6ti2o**); a doc that needs a different owner must name one in
the table. "Last changed" is the last commit touching the file on this
branch (`git log -1 --format=%cs`), re-measured 2026-12-07 at main 5937f5d4 (docs-rewrite, Lane W1; was 2026-12-05 at main 5752aa86, docs-restructure; was 1f8bcb64, docs-refresh-3). A recent date
is not proof the doc is accurate — it is proof the doc was touched.
Staleness is decided by the drift check (below), not by this table.

How to use this inventory: each row names one file, its owner, the date of the last commit touching it, and what it is for. Use the Owner column when you need to know who a doc belongs to (a doc without an owner here defaults to the repository owner); use Last changed to find docs that have not been touched in a while — then check whether the code they describe has moved since, because that is what staleness means here. The long count history in the paragraph above is the audit trail of how this inventory grew from 66 rows to 235; read it when a row is missing and you need to know which pass was supposed to have added it.

## Conventions (item 29)

- **One home per fact.** A fact lives in exactly one doc; other docs
 link to it instead of copying it. The README owns its subject and
 links its children rather than copying detail.
- **`docs:affected`.** Every code change lists its affected docs in the
 commit message or the change description, as `docs:affected:
 <paths>`. A source-prefix match (the changed file's directory matches
 a doc's subject) is a mandatory review prompt, not proof the prose
 needs a diff: the reviewer checks whether the prose changed, and
 says so either way.
- **Drift check.** CI `docs-checks` runs a code-versus-doc last-change
 comparison beyond the link checker: for each doc with a named code
 subject, if the code changed after the doc, the check fails with the
 doc's name. The comparison uses `git log` dates and merge-base
 ancestry (see `documentation-and-adrs`: a doc whose staleness cannot
 be determined is reported as "can't tell", never as current).
- **Fresh-reader test.** Before accepting a substantial change to
 `README.md` or `WALLET_BUILDER.md`, a fresh agent given only the doc
 must perform its task. A doc that fails the fresh-reader test is not
 accepted, however well it reads.
- **TEMP-VERIFY marker rule.** A temporary test hook is marked
 `TEMP-VERIFY` in the code and grepped before commit
 (`grep -rn "TEMP-VERIFY" -- apps/web/src scripts tools`). A
 TEMP-VERIFY marker that survives into a commit is a failed check.
- **Diagrams.** Code-derived diagrams (adapter boundary, vault state
 machine, refresh dataflow) are generated from the code, not drawn by
 hand; a validation gate fails CI when a diagram drifts from the code
 it describes. No hand-drawn diagram is a source of truth.
- **Change logs are appended, never rewritten.** A doc with a change log
 gains a dated entry saying why it changed. Git keeps the old text;
 the log is the only record of the reasons.
- **Index.** `docs/index.md` is the docs sidebar/index (Diátaxis:
 tutorials, how-to, reference, explanation). Do not create a second
 docs root.

## Inventory

### Numbered guides (Docs 01–16)

| Doc | Owner | Last changed | Notes |
| --- | --- | --- | --- |
| `docs/01-fundamentals/README.md` | Pr3eve6ti2o | 2026-12-05 | HD wallet fundamentals: entropy, BIP-39 mnemonic and seed derivation. |
| `docs/02-chains/README.md` | Pr3eve6ti2o | 2026-12-05 | Chain guides: derivation, address formats and chain policy. Edited 2026-12-05 by the UI + Docs 20h programme Lane D (docs) — Starknet history correction + Free/Paid pointer (the Phase 3 "do not edit" note referred to a Phase 3 lane, now over). |
| `docs/03-tools-and-repositories/README.md` | Pr3eve6ti2o | 2026-12-05 | Tool and repository map: which repo or tool owns each job. |
| `docs/04-wallet-generation/README.md` | Pr3eve6ti2o | 2026-12-05 | Wallet generation: the one-time trusted operation, ten steps via generate.js. |
| `docs/05-watch-only/README.md` | Pr3eve6ti2o | 2026-12-02 | Watch-only derivation: create receiving addresses from public material only. |
| `docs/05-watch-only/gui-watch-only-workflow.md` | Pr3eve6ti2o | 2026-11-19 | GUI watch-only workflow (TON): address-only import procedure; M-39 OPEN, no verified withdrawal. |
| `docs/05-watch-only/ton-watch-only-testing.md` | Pr3eve6ti2o | 2026-11-19 | TON watch-only testing: wallet options, compatibility evidence and safe import procedure (lane T24). |
| `docs/06-tracking/README.md` | Pr3eve6ti2o | 2026-12-05 | Wallet tracking: balances, history and transactions per chain, cheapest setup first. |
| `docs/07-payment-tracking/README.md` | Pr3eve6ti2o | 2026-12-02 | Payment tracking: whether an observed chain event satisfies a payment request. |
| `docs/08-security-recovery/README.md` | Pr3eve6ti2o | 2026-12-03 | Security and recovery: what the guide does not promise, then the protections. |
| `docs/09-signing-and-hardware/README.md` | Pr3eve6ti2o | 2026-12-03 | Signing, descriptors, PSBT and hardware signers; signing stays in a separate trust domain. |
| `docs/10-operations-and-testing/README.md` | Pr3eve6ti2o | 2026-12-04 | Operations and testing: clean-machine run, independent verification, release gates. |
| `docs/11-trust-wallet-and-independent-verification/README.md` | Pr3eve6ti2o | 2026-12-04 | Canonical fixture home (§5.3). |
| `docs/12-chain-registry-and-assets/README.md` | Pr3eve6ti2o | 2026-12-05 | Chain registry and asset metadata: upstream registry interpretation, Bawa's own chain support, token identity. Edited 2026-12-05 by the UI + Docs 20h programme Lane D (docs) — BSC/Base 6/10 correction + Free/Paid pointer (the Phase 3 "do not edit" note referred to a Phase 3 lane, now over). |
| `docs/13-wallet-app-architecture/README.md` | Pr3eve6ti2o | 2026-12-05 | Wallet app architecture: layered key management, watch-only, signing and UI with explicit boundaries. |
| `docs/14-wallet-app-implementation/README.md` | Pr3eve6ti2o | 2026-12-05 | Wallet app implementation, module by module, with fixture gate and build-from-scratch checklist. |
| `docs/15-threat-model-and-theft-prevention/README.md` | Pr3eve6ti2o | 2026-12-02 | Threat model and theft prevention: threats named, free and paid fixes layered. |
| `docs/16-security-decision-guide/README.md` | Pr3eve6ti2o | 2026-12-01 | Security decision guide: free vs paid route by holder type, budget and skill. |

### Specialist guides

| Doc | Owner | Last changed | Notes |
| --- | --- | --- | --- |
| `docs/web-wallet/WEB-GUIDE.md` | Pr3eve6ti2o | 2026-12-05 | Web wallet guide: build the non-custodial web wallet (four testnets). |
| `docs/android-wallet/ANDROID-GUIDE.md` | Pr3eve6ti2o | 2026-12-03 | Android wallet guide: watch-only app over Trust Wallet Core 4.8.4. |
| `docs/mainnet/MAINNET-GUIDE.md` | Pr3eve6ti2o | 2026-12-05 | Mainnet guide (Doc 4): non-custodial wallet on BTC, ETH, TRON and TON mainnets. |
| `docs/mainnet/MAINNET-GUARDS.md` | Pr3eve6ti2o | 2026-11-12 | Mainnet guards (T25): gate mainnet test work so temporary unfunded credentials can never leak. |
| `docs/mainnet/MAINNET-SIGNING.md` | Pr3eve6ti2o | 2026-12-03 | Mainnet local signing (T35): local-only signing of T33 unsigned transactions, 11-check preflight. |
| `docs/mainnet/MAINNET-UNSIGNED-TX.md` | Pr3eve6ti2o | 2026-12-02 | Offline unsigned transactions (T33): build unsigned native-asset transactions entirely offline. |
| `docs/mainnet/MAINNET-VECTORS.md` | Pr3eve6ti2o | 2026-12-02 | Mainnet derivation vectors (pinned): published test-vector fixtures; never fund. |
| `docs/mainnet/M35-REHEARSAL-PROCEDURE.md` | Pr3eve6ti2o | 2026-12-04 | M-35 rehearsal procedure (draft, DO NOT EXECUTE — funding declined, addresses retired). |
| `docs/android-evidence.md` | Pr3eve6ti2o | 2026-12-02 | Android evidence (Phase 7): first-hand build and test record with toolchain pins. |

### Reference and index

| Doc | Owner | Last changed | Notes |
| --- | --- | --- | --- |
| `docs/index.md` | Pr3eve6ti2o | 2026-12-06 | The docs sidebar/index. No second docs root. |
| `docs/README.md` | Pr3eve6ti2o | 2026-12-05 | Documentation map. |
| `docs/README-FULL.md` | Pr3eve6ti2o | 2026-12-06 | Preserved README, 1,333 lines / 89,170 bytes at docs-refresh-3 (2026-12-05; was 1,333 lines / 89,229 bytes at the docs-refresh-2 rebase onto cafe6cf0 (2026-12-04; was 1,333 lines / 89,029 bytes at the docs-refresh-2 first pass, 2026-12-04; was 1,329 lines / 86,738 bytes at the Lane G merge, 2026-12-03; was 1,327 lines / 85,390 bytes at the fix-audit-3 merge; was 1,326 lines / 83,940 bytes at main `4f9b33d9`; was 1,318 lines; 1,308 at the 2026-11-14 preservation; the currency note at the top is updated as the tree moves; updated by docs-refresh-2, 2026-12-04, and by fix-audit-3 Lane F, 2026-12-02, audit-redo finding 1F-F15, and by fix-audit-3 Lane B, 2026-12-02, C-H02/C-H04/C-M50). |
| `docs/CAPABILITY-MAP.md` | Pr3eve6ti2o | 2026-12-04 | Capability map: implementation status per capability, with dated gate re-pins. |
| `docs/WALLET-INVENTORY.md` | Pr3eve6ti2o | 2026-12-06 | Wallet inventory: what the Bawa web wallet is and does today, every claim read from the code at main 5937f5d4 (docs-rewrite). |
| `docs/GLOSSARY.md` | Pr3eve6ti2o | 2026-12-05 | Terminology reference for the guide set, including the programme-code section (G-02, S1–S6, 1A-F35, C-M15). |
| `docs/FAQ.md` | Pr3eve6ti2o | 2026-12-02 | Frequently asked questions: short answers on derivation, tracking, signing, security and recovery. |
| `docs/FREE-PAID-GUIDE.md` | Pr3eve6ti2o | 2026-12-06 | Free or Paid: Free and Paid paths side by side for every chain and service; per-chain decision table for the 30 payable chains (UI + Docs 20h programme, Lane D). |
| `docs/FREE-INFRASTRUCTURE.md` | Pr3eve6ti2o | 2026-12-06 | Free infrastructure for a wallet builder: RPC providers, price and market-data APIs, explorers, indexers, faucets and file storage, every row checked against the provider page 2026-12-07 (docs-rewrite). |
| `docs/DEFILLAMA.md` | Pr3eve6ti2o | 2026-12-08 | DefiLlama free and paid: what the platform tracks, the Open, Pro, API and Enterprise tiers, the TVL methodology, and how Bawa uses the free API (DefiLlama guide pass). |
| `docs/FURTHER-READING.md` | Pr3eve6ti2o | 2026-12-01 | Further reading: primary specifications and upstream sources to consult alongside the guide. |
| `docs/REFERENCES.md` | Pr3eve6ti2o | 2026-12-01 | Canonical references: primary specifications and upstream projects Bawa relies on. |
| `docs/RECOVERY.md` | Pr3eve6ti2o | 2026-12-02 | Recovery procedure: recover from the mnemonic or seed bundle; test before funding. |
| `docs/TESTING.md` | Pr3eve6ti2o | 2026-12-06 | Testing strategy: layered testing with required standards-vector coverage. |
| `docs/IMPLEMENTATION.md` | Pr3eve6ti2o | 2026-12-03 | Reference implementation: one-time wallet creation and watch-only public derivation. |
| `docs/registry-maintenance.md` | Pr3eve6ti2o | 2026-12-03 | Registry maintenance: how the builder registries catalogue profiles, chains, engines and UI. |
| `docs/sample-requests.md` | Pr3eve6ti2o | 2026-12-05 | Sample requests: the three builder requests (web, Android, multi-chain) with commands and outcomes. |
| `docs/wallet-reference-map.md` | Pr3eve6ti2o | 2026-12-03 | Wallet reference map: panel-rebuild research report, transcribed with repo-verified facts. |
| `docs/engine-reproducibility.md` | Pr3eve6ti2o | 2026-12-04 | Engine smoke suite 457 checks pass (2026-12-03, merged fix-audit-3 tip). |
| `docs/accessibility-review.md` | Pr3eve6ti2o | 2026-12-02 | Accessibility review: Phase 9 WCAG 2.2 AA snapshot of the Phases 6–7 checkout. |
| `docs/UI-UX-CATALOGUE.md` | Pr3eve6ti2o | 2026-12-03 | UI/UX catalogue: bounded choice catalogue for AI template selection (UI-TEMPLATE-REGISTRY.yaml). |
| `docs/WALLET-UI-TEMPLATES.md` | Pr3eve6ti2o | 2026-12-07 | Wallet UI templates: a reference an AI builder can build wallet UI from — ten new screen templates, twenty verified repositories, shared design tokens (docs-rewrite); 71 screenshots linked from docs/wallet-ui-templates/screenshots/ (templates-screenshots). |
| `docs/WALLET-UI-TEMPLATES-ANDROID.md` | Pr3eve6ti2o | 2026-12-07 | Android wallet UI templates: a reference an AI builder can build Android wallet UI from — nine Android screen templates (Welcome, Portfolio, Asset Detail, Receive/QR, Send, Activity, Networks/Wallets/Security) plus Material 3 platform patterns and research-only templates, grounded in the real Android app at main 6be33eb9 (templates-android). |
| `docs/WALLET-BUILD-SKILL.md` | Pr3eve6ti2o | 2026-12-08 | Wallet-build skill (router, 214 lines): what the skill is, the standing rules, the workflows and the reading-order map for the 7 reference files in docs/wallet-build-skill/. Mined from 736 recounted chat turns, MEMORY.md, DECISIONS.md, the guide docs and 538 inventoried programme reports, with a source per rule (wallet-build-skill). |
| `docs/wallet-build-skill/display.md` | Pr3eve6ti2o | 2026-12-08 | Wallet-build skill reference: screens, value cells, lists, sorting, Send/Receive flows, QR codes, accounts, rotation and import (229 lines, 184 rules, source-tagged). |
| `docs/wallet-build-skill/prices-loading.md` | Pr3eve6ti2o | 2026-12-08 | Wallet-build skill reference: price sources and fallback order, failure triage and reason tokens, token verification, freshness and operating rules (177 lines, 138 rules, source-tagged). |
| `docs/wallet-build-skill/navigation-layout.md` | Pr3eve6ti2o | 2026-12-08 | Wallet-build skill reference: screens and routes, viewports, fit, nav, sidebar and touch targets (109 lines, 73 rules, source-tagged). |
| `docs/wallet-build-skill/style-copy.md` | Pr3eve6ti2o | 2026-12-08 | Wallet-build skill reference: colours, tokens, copy, docs writing rules, voice, templates, type and accessibility (114 lines, 75 rules, source-tagged). |
| `docs/wallet-build-skill/process.md` | Pr3eve6ti2o | 2026-12-08 | Wallet-build skill reference: gates, live-preview verification, deep testing bar, fix review and decisions, branches, merges and publish, vault/secrets/signing, recovery, verification method, docs rules, audit toolchain, release gates, signing ceremony, fees and swap (287 lines, 239 rules, source-tagged). |
| `docs/wallet-build-skill/chains-providers.md` | Pr3eve6ti2o | 2026-12-08 | Wallet-build skill reference: chains, registry, derivation, engine, WASM, providers, broadcast and tokens (156 lines, 117 rules, source-tagged). |
| `docs/wallet-build-skill/status.md` | Pr3eve6ti2o | 2026-12-08 | Wallet-build skill reference: what is done and settled versus what is still open and needs the owner's word (127 lines, 106 rules, source-tagged). |
| `docs/wallet-ui-templates/screenshots/1inch-store-strip-1920.png` | Pr3eve6ti2o | 2026-12-07 | Template screenshot: 1inch store strip (templates-screenshots). |
| `docs/wallet-ui-templates/screenshots/bitget-store-strip-1920.png` | Pr3eve6ti2o | 2026-12-07 | Template screenshot: Bitget store strip (templates-screenshots). |
| `docs/wallet-ui-templates/screenshots/coinbase-home-portfolio.png` | Pr3eve6ti2o | 2026-12-07 | Template screenshot: Coinbase home portfolio (templates-screenshots). |
| `docs/wallet-ui-templates/screenshots/coinbase-receive-bitcoin-qr.png` | Pr3eve6ti2o | 2026-12-07 | Template screenshot: Coinbase Bitcoin receive QR (templates-screenshots). |
| `docs/wallet-ui-templates/screenshots/coinbase-store-strip-1920.png` | Pr3eve6ti2o | 2026-12-07 | Template screenshot: Coinbase Wallet store strip (templates-screenshots). |
| `docs/wallet-ui-templates/screenshots/coinbase-transactions-empty.png` | Pr3eve6ti2o | 2026-12-07 | Template screenshot: Coinbase transactions empty (templates-screenshots). |
| `docs/wallet-ui-templates/screenshots/coinbase-welcome-get-started.png` | Pr3eve6ti2o | 2026-12-07 | Template screenshot: Coinbase Wallet welcome (templates-screenshots). |
| `docs/wallet-ui-templates/screenshots/cryptowallet-portfolio-pos-tokens.png` | Pr3eve6ti2o | 2026-12-07 | Template screenshot: Portfolio PoS tokens concept (templates-screenshots). |
| `docs/wallet-ui-templates/screenshots/debank-portfolio-desktop.png` | Pr3eve6ti2o | 2026-12-07 | Template screenshot: DeBank portfolio desktop (templates-screenshots). |
| `docs/wallet-ui-templates/screenshots/debank-whale-tracking-desktop.png` | Pr3eve6ti2o | 2026-12-07 | Template screenshot: DeBank whale tracking desktop (templates-screenshots). |
| `docs/wallet-ui-templates/screenshots/defi-markets-dark-desktop.png` | Pr3eve6ti2o | 2026-12-07 | Template screenshot: DeFi markets dark desktop (templates-screenshots). |
| `docs/wallet-ui-templates/screenshots/dribbble-crypto-wallet-app-grid.png` | Pr3eve6ti2o | 2026-12-07 | Template screenshot: Crypto wallet app grid (templates-screenshots). |
| `docs/wallet-ui-templates/screenshots/dribbble-nft-wallet-grid.png` | Pr3eve6ti2o | 2026-12-07 | Template screenshot: NFT wallet grid (templates-screenshots). |
| `docs/wallet-ui-templates/screenshots/dribbble-staking-grid.png` | Pr3eve6ti2o | 2026-12-07 | Template screenshot: Staking grid (templates-screenshots). |
| `docs/wallet-ui-templates/screenshots/dribbble-swap-coin-grid.png` | Pr3eve6ti2o | 2026-12-07 | Template screenshot: Swap coin grid (templates-screenshots). |
| `docs/wallet-ui-templates/screenshots/dribbble-swap-component-dark.png` | Pr3eve6ti2o | 2026-12-07 | Template screenshot: Swap component dark (templates-screenshots). |
| `docs/wallet-ui-templates/screenshots/exodus-portfolio-dark-desktop.png` | Pr3eve6ti2o | 2026-12-07 | Template screenshot: Exodus portfolio dark desktop (templates-screenshots). |
| `docs/wallet-ui-templates/screenshots/exodus-store-strip-1920.png` | Pr3eve6ti2o | 2026-12-07 | Template screenshot: Exodus store strip (templates-screenshots). |
| `docs/wallet-ui-templates/screenshots/family-wallet-creation.png` | Pr3eve6ti2o | 2026-12-07 | Template screenshot: Family wallet creation (templates-screenshots). |
| `docs/wallet-ui-templates/screenshots/floow-send-receive-hero.png` | Pr3eve6ti2o | 2026-12-07 | Template screenshot: Send and receive hero (templates-screenshots). |
| `docs/wallet-ui-templates/screenshots/keplr-store-strip-1920.png` | Pr3eve6ti2o | 2026-12-07 | Template screenshot: Keplr store strip (templates-screenshots). |
| `docs/wallet-ui-templates/screenshots/ledger-store-strip-1920.png` | Pr3eve6ti2o | 2026-12-07 | Template screenshot: Ledger Live store strip (templates-screenshots). |
| `docs/wallet-ui-templates/screenshots/mahadi-send-home.png` | Pr3eve6ti2o | 2026-12-07 | Template screenshot: Send home (templates-screenshots). |
| `docs/wallet-ui-templates/screenshots/metamask-home-onboarding.png` | Pr3eve6ti2o | 2026-12-07 | Template screenshot: MetaMask home onboarding concept (templates-screenshots). |
| `docs/wallet-ui-templates/screenshots/metamask-home-send-swap-password.png` | Pr3eve6ti2o | 2026-12-07 | Template screenshot: MetaMask home send swap password concept (templates-screenshots). |
| `docs/wallet-ui-templates/screenshots/metamask-know-your-transaction.png` | Pr3eve6ti2o | 2026-12-07 | Template screenshot: MetaMask Know Your Transaction (templates-screenshots). |
| `docs/wallet-ui-templates/screenshots/metamask-onboarding-create-import.png` | Pr3eve6ti2o | 2026-12-07 | Template screenshot: MetaMask onboarding create or import concept (templates-screenshots). |
| `docs/wallet-ui-templates/screenshots/metamask-portfolio-desktop.png` | Pr3eve6ti2o | 2026-12-07 | Template screenshot: MetaMask Portfolio desktop (templates-screenshots). |
| `docs/wallet-ui-templates/screenshots/metamask-send-error-state.png` | Pr3eve6ti2o | 2026-12-07 | Template screenshot: MetaMask send error state (templates-screenshots). |
| `docs/wallet-ui-templates/screenshots/metamask-store-strip-1920.png` | Pr3eve6ti2o | 2026-12-07 | Template screenshot: MetaMask store strip (templates-screenshots). |
| `docs/wallet-ui-templates/screenshots/mobbin-wallet-balance-grid.png` | Pr3eve6ti2o | 2026-12-07 | Template screenshot: Wallet balance grid (templates-screenshots). |
| `docs/wallet-ui-templates/screenshots/okx-create-wallet-backup.png` | Pr3eve6ti2o | 2026-12-07 | Template screenshot: OKX create wallet backup (templates-screenshots). |
| `docs/wallet-ui-templates/screenshots/okx-store-strip-1920.png` | Pr3eve6ti2o | 2026-12-07 | Template screenshot: OKX store strip (templates-screenshots). |
| `docs/wallet-ui-templates/screenshots/phantom-browse-discover.png` | Pr3eve6ti2o | 2026-12-07 | Template screenshot: Phantom Browse and Discover (templates-screenshots). |
| `docs/wallet-ui-templates/screenshots/phantom-home-dark.png` | Pr3eve6ti2o | 2026-12-07 | Template screenshot: Phantom dark home (templates-screenshots). |
| `docs/wallet-ui-templates/screenshots/phantom-home-portfolio.png` | Pr3eve6ti2o | 2026-12-07 | Template screenshot: Phantom home portfolio (templates-screenshots). |
| `docs/wallet-ui-templates/screenshots/phantom-import-accounts-dark.png` | Pr3eve6ti2o | 2026-12-07 | Template screenshot: Phantom import accounts dark (templates-screenshots). |
| `docs/wallet-ui-templates/screenshots/phantom-import-accounts.png` | Pr3eve6ti2o | 2026-12-07 | Template screenshot: Phantom import accounts (templates-screenshots). |
| `docs/wallet-ui-templates/screenshots/phantom-store-strip-1920.png` | Pr3eve6ti2o | 2026-12-07 | Template screenshot: Phantom store strip (templates-screenshots). |
| `docs/wallet-ui-templates/screenshots/pixlpin-buy-usdc-bank-transfer.png` | Pr3eve6ti2o | 2026-12-07 | Template screenshot: Buy USDC by bank transfer (templates-screenshots). |
| `docs/wallet-ui-templates/screenshots/pixlpin-send-asset-allowance.png` | Pr3eve6ti2o | 2026-12-07 | Template screenshot: Send asset with allowance (templates-screenshots). |
| `docs/wallet-ui-templates/screenshots/rabby-send-simulation.png` | Pr3eve6ti2o | 2026-12-07 | Template screenshot: Rabby send simulation (templates-screenshots). |
| `docs/wallet-ui-templates/screenshots/rabby-store-strip-1920.png` | Pr3eve6ti2o | 2026-12-07 | Template screenshot: Rabby store strip (templates-screenshots). |
| `docs/wallet-ui-templates/screenshots/rainbow-home-empty.png` | Pr3eve6ti2o | 2026-12-07 | Template screenshot: Rainbow empty home (templates-screenshots). |
| `docs/wallet-ui-templates/screenshots/rainbow-settings-theme.png` | Pr3eve6ti2o | 2026-12-07 | Template screenshot: Rainbow settings and theme (templates-screenshots). |
| `docs/wallet-ui-templates/screenshots/rainbow-stake.png` | Pr3eve6ti2o | 2026-12-07 | Template screenshot: Rainbow stake (templates-screenshots). |
| `docs/wallet-ui-templates/screenshots/rainbow-store-strip-1920.png` | Pr3eve6ti2o | 2026-12-07 | Template screenshot: Rainbow store strip (templates-screenshots). |
| `docs/wallet-ui-templates/screenshots/rainbow-token-detail-eth.png` | Pr3eve6ti2o | 2026-12-07 | Template screenshot: Rainbow token detail ETH (templates-screenshots). |
| `docs/wallet-ui-templates/screenshots/robertlicau-swap-portfolio-nfts.png` | Pr3eve6ti2o | 2026-12-07 | Template screenshot: Swap portfolio NFTs concept (templates-screenshots). |
| `docs/wallet-ui-templates/screenshots/safe-signin-workspace-desktop.png` | Pr3eve6ti2o | 2026-12-07 | Template screenshot: Safe sign-in desktop (templates-screenshots). |
| `docs/wallet-ui-templates/screenshots/seed-phrase-onboarding-kairos.png` | Pr3eve6ti2o | 2026-12-07 | Template screenshot: Seed phrase onboarding (templates-screenshots). |
| `docs/wallet-ui-templates/screenshots/solflare-onboarding-desktop.png` | Pr3eve6ti2o | 2026-12-07 | Template screenshot: Solflare entry desktop (templates-screenshots). |
| `docs/wallet-ui-templates/screenshots/solflare-welcome-recovery-desktop.png` | Pr3eve6ti2o | 2026-12-07 | Template screenshot: Solflare welcome and recovery desktop (templates-screenshots). |
| `docs/wallet-ui-templates/screenshots/swap-interface-light-mode.png` | Pr3eve6ti2o | 2026-12-07 | Template screenshot: Swap interface light mode (templates-screenshots). |
| `docs/wallet-ui-templates/screenshots/transaction-history.png` | Pr3eve6ti2o | 2026-12-07 | Template screenshot: Transaction history (templates-screenshots). |
| `docs/wallet-ui-templates/screenshots/trezor-dashboard-concept-desktop.png` | Pr3eve6ti2o | 2026-12-07 | Template screenshot: Trezor dashboard concept desktop (templates-screenshots). |
| `docs/wallet-ui-templates/screenshots/trust-create-or-import.png` | Pr3eve6ti2o | 2026-12-07 | Template screenshot: Trust Wallet create or import (templates-screenshots). |
| `docs/wallet-ui-templates/screenshots/trust-home-1920.png` | Pr3eve6ti2o | 2026-12-07 | Template screenshot: Trust Wallet home (templates-screenshots). |
| `docs/wallet-ui-templates/screenshots/trust-home-portfolio.png` | Pr3eve6ti2o | 2026-12-07 | Template screenshot: Trust Wallet home portfolio (templates-screenshots). |
| `docs/wallet-ui-templates/screenshots/trust-passcode-create.png` | Pr3eve6ti2o | 2026-12-07 | Template screenshot: Trust Wallet create passcode (templates-screenshots). |
| `docs/wallet-ui-templates/screenshots/trust-staking-earn.png` | Pr3eve6ti2o | 2026-12-07 | Template screenshot: Trust staking and earn (templates-screenshots). |
| `docs/wallet-ui-templates/screenshots/trust-store-strip-1920.png` | Pr3eve6ti2o | 2026-12-07 | Template screenshot: Trust Wallet store strip (templates-screenshots). |
| `docs/wallet-ui-templates/screenshots/trust-token-detail-annotated.png` | Pr3eve6ti2o | 2026-12-07 | Template screenshot: Trust token detail annotated (templates-screenshots). |
| `docs/wallet-ui-templates/screenshots/trust-token-price-convert.png` | Pr3eve6ti2o | 2026-12-07 | Template screenshot: Trust token price convert (templates-screenshots). |
| `docs/wallet-ui-templates/screenshots/uniswap-home-swap-token-search.png` | Pr3eve6ti2o | 2026-12-07 | Template screenshot: Uniswap home swap token search concept (templates-screenshots). |
| `docs/wallet-ui-templates/screenshots/uniswap-store-strip-1920.png` | Pr3eve6ti2o | 2026-12-07 | Template screenshot: Uniswap Wallet store strip (templates-screenshots). |
| `docs/wallet-ui-templates/screenshots/uniswap-swap-desktop.png` | Pr3eve6ti2o | 2026-12-07 | Template screenshot: Uniswap swap desktop (templates-screenshots). |
| `docs/wallet-ui-templates/screenshots/uniswap-swap-screen-annotated.png` | Pr3eve6ti2o | 2026-12-07 | Template screenshot: Uniswap swap screen annotated (templates-screenshots). |
| `docs/wallet-ui-templates/screenshots/wallet-register-login-verify.png` | Pr3eve6ti2o | 2026-12-07 | Template screenshot: Register login verify concept (templates-screenshots). |
| `docs/wallet-ui-templates/screenshots/zerion-loading-skeleton-desktop.png` | Pr3eve6ti2o | 2026-12-07 | Template screenshot: Zerion loading skeleton desktop (templates-screenshots). |
| `docs/wallet-ui-templates/screenshots/zerion-markets-desktop.png` | Pr3eve6ti2o | 2026-12-07 | Template screenshot: Zerion markets desktop (templates-screenshots). |
| `docs/UI-UX-REFERENCE-RESEARCH.md` | Pr3eve6ti2o | 2026-11-19 | UI/UX reference research: historical layout-page research (2026-11-18, panel-rebuild/ui-ux). |
| `docs/EXTERNAL-TOOLS.md` | Pr3eve6ti2o | 2026-11-14 | External tools: recommended libraries, frameworks, SDKs and UI sources, verified first-hand. |
| `docs/EXTERNAL-TOOLS-RESEARCH-NOTES.md` | Pr3eve6ti2o | 2026-12-02 | External-tools research notes (lane D4): verification method and raw evidence locations. |
| `docs/AI-WALLET-BUILDER-IMPLEMENTATION-PLAN.md` | Pr3eve6ti2o | 2026-12-04 | Governs architecture, phases, templates, gates, decisions. |
| `docs/vault-design.md` | Lane P2 | 2026-12-03 | Vault envelope, backup/migration, error table, KDF evaluation. |
| `docs/custody.md` | Lane P2 | 2026-12-03 | Custody guarantees/non-guarantees, unlock behaviour, test identities. |
| `docs/DECISIONS.md` | Pr3eve6ti2o | 2026-12-05 | Decisions register (§1–§83): owner-delegated decisions with evidence and outcomes. |
| `docs/RENAME-MAP.md` | Pr3eve6ti2o | 2026-12-02 | Rename map (env/file renames). |
| `docs/SECURITY-RELEASE-GATES.md` | Pr3eve6ti2o | 2026-12-02 | Security release gates (renamed from lowercase `security-release-gates.md`). |
| `docs/preview/README.md` | Pr3eve6ti2o | 2026-12-05 | Preview screenshots index — 47 PNGs used by the guides and the marketing programme. |

### Programme records

| Doc | Owner | Last changed | Notes |
| --- | --- | --- | --- |
| `docs/CREATE-EXAMPLE-WALLET.md` | Pr3eve6ti2o | 2026-12-06 | Create the example web wallet from a clean checkout. |
| `docs/UI-UX-FIXES-PROGRAMME.md` | Pr3eve6ti2o | 2026-12-06 | UI/UX Fixes programme record: 21 items, merged into panel-rebuild/token-gaps (4eb0242). |
| `docs/UI-UX-ROUND2-PROGRAMME.md` | Pr3eve6ti2o | 2026-12-04 | UI/UX Round 2 programme record: 10 items, merged into panel-rebuild/token-gaps (6147b74). |
| `docs/REVERIFY-PROGRAMME.md` | Pr3eve6ti2o | 2026-12-04 | Reverify + Professional Polish programme record: 5 lanes, merged into panel-rebuild/token-gaps. |
| `docs/REVERIFY-CHECKLIST.md` | Pr3eve6ti2o | 2026-12-04 | Reverify checklist: every owner order 2026-11-22 to 2026-11-23, with verdict and evidence per order. |

### Security

| Doc | Owner | Last changed | Notes |
| --- | --- | --- | --- |
| `docs/SECURITY.md` | Pr3eve6ti2o | 2026-12-05 | Canonical security summary. |
| `docs/SECURITY-FINDINGS.md` | Pr3eve6ti2o | 2026-12-03 | Canonical findings register (14 items). Deferral decisions live in the root `SECURITY-FINDINGS.md`. |
| `docs/SECURITY-AUDIT-TOOLCHAIN.md` | Pr3eve6ti2o | 2026-12-02 | Audit toolchain (§6: ecdsa adjudication). |

### ADRs

| Doc | Owner | Last changed | Notes |
| --- | --- | --- | --- |
| `docs/adr/README.md` | Pr3eve6ti2o | 2026-12-02 | ADR index. |
| `docs/adr/0001-wallet-core-pin.md` | Pr3eve6ti2o | 2026-12-03 | Engine pin 4.9.3. |
| `docs/adr/0002-ai-wallet-builder.md` | Pr3eve6ti2o | 2026-12-02 | ADR-0002: Bawa as AI Wallet Builder (owner pivot 2026-11-10). |
| `docs/adr/0003-mainnet-first.md` | Pr3eve6ti2o | 2026-12-03 | ADR-0003: mainnet-first direction (owner order 2026-11-14). |
| `docs/adr/0004-monorepo-by-deployable.md` | Pr3eve6ti2o | 2026-11-14 | ADR-0004: single repository organised by deployable. |
| `docs/adr/0005-adopted-libraries.md` | Pr3eve6ti2o | 2026-12-03 | ADR-0005: adopted libraries for the guide and tools. |
| `docs/adr/0006-use-case-split.md` | Pr3eve6ti2o | 2026-12-02 | ADR-0006: split the guide into numbered use-case sections. |
| `docs/adr/0007-price-feed-provider.md` | Pr3eve6ti2o | 2026-12-03 | CoinGecko keyless price feed provider. |
| `docs/adr/0008-ecdsa-residual-risk.md` | Pr3eve6ti2o | 2026-12-01 | ECDSA residual-risk acceptance; review date 2027-05-20. |
| `docs/adr/0009-fetchjson-no-retry.md` | Lane P5 | 2026-11-21 | New in this lane (item 29). Single-attempt transport. |
| `docs/adr/0010-guide-scope-extension.md` | Pr3eve6ti2o | 2026-11-21 | Guide scope extension beyond ten sections; supersedes ADR-0006's ten-section scope. Renumbered from 0009 by the layout-rebuild merge (2026-11-22). |

### Process docs (this lane, item 25/26/29/32/34)

| Doc | Owner | Last changed | Notes |
| --- | --- | --- | --- |
| `docs/inventory.md` | Lane P5 | 2026-12-05 | This file. |
| `docs/wallet-lifecycle.md` | Lane P5 | 2026-12-02 | Unlock → sign → broadcast → refresh. |
| `docs/review-rules.md` | Lane P5 | 2026-12-01 | Per-path rules, severity taxonomy, review workflow. |
| `docs/release-procedure.md` | Lane P5 | 2026-12-03 | Tagged baseline + rollback (full ceremony deferred). |
| `docs/launch-checklist.md` | Lane P5 | 2026-12-02 | Pre-B-1 checklist. |
| `docs/runbooks/refresh-failure.md` | Lane P5 | 2026-12-02 | Refresh failure states and triage. |
| `docs/runbooks/ton-refresh.md` | Lane P5 | 2026-12-01 | TON flakiness. |
| `docs/runbooks/price-feed.md` | Lane P5 | 2026-12-03 | Price feed by reference only (multichain-create). |
| `docs/audits/README.md` | Lane P5 | 2026-12-04 | Audit evidence trail: index of audit and review evidence, mapped to commits. |

### Live docs moved out of Archive (2026-12-01, Phase 4 Lane 4E)

These 27 rows sat under the Archive heading although the files are live
guidance, dated programme/fix records, or live reference — not archive
evidence. Moved here so the Archive section holds only `docs/archive/` files.

| Doc | Owner | Last changed | Notes |
| --- | --- | --- | --- |
| `docs/BSC-SEND-FIX.md` | Pr3eve6ti2o | 2026-12-01 | Dated fix record: EVM signer generalised to chainId 56. |
| `docs/CREATE-THIS-SPEC.md` | Pr3eve6ti2o | 2026-12-06 | The single 'create this' specification (§0–§32); canonical guide entry point. |
| `docs/DEEP-AUDIT-DEVNET-PROGRAMME.md` | Pr3eve6ti2o | 2026-12-04 | Deep Audit + Devnet E2E programme record: 5 lanes, merged into token-gaps (2026-11-23). |
| `docs/DESIGN-SYSTEM.md` | Pr3eve6ti2o | 2026-12-03 | Design system (tokens, contrast, 44 px rule, breakpoints, per-section placement); moved into the repo by the guide-update pass. |
| `docs/DEVNET-SEND-CRASH-FIX.md` | Pr3eve6ti2o | 2026-12-02 | Dated fix record. |
| `docs/EXPANSION-PROGRAMME.md` | Pr3eve6ti2o | 2026-12-04 | Expansion programme record: 80+ chains, Solana sending fix, captcha merge, smoothness pass. |
| `docs/FINISH-PRODUCT-PROGRAMME.md` | Pr3eve6ti2o | 2026-12-04 | Finish the Product programme record: merged into token-gaps (8191b2c). |
| `docs/FIX-ALL-PROGRAMME.md` | Pr3eve6ti2o | 2026-12-02 | Dated programme record. |
| `docs/GAP-ANALYSIS.md` | Pr3eve6ti2o | 2026-12-04 | Gap register; reframed for the 87-chain tree by the guide-update pass. |
| `docs/HOW-IT-WORKS.md` | Pr3eve6ti2o | 2026-12-05 | How-it-works with the accuracy trace; updated by the guide-update pass. |
| `docs/M9-NOT-BUILT.md` | Pr3eve6ti2o | 2026-11-27 | Dated M9 record: okx-dex-market NOT-BUILT (live probes 402/401). |
| `docs/TOOLS.md` | Pr3eve6ti2o | 2026-12-02 | Tool paths (mmdc persistent install, never `/tmp`); added 2026-11-28, Lane 3 mmdc fix (DECISIONS.md §49). |
| `docs/MARKETING-FIX-PROGRAMME.md` | Pr3eve6ti2o | 2026-12-02 | Dated programme record. |
| `docs/README-MARKETING-PROGRAMME.md` | Pr3eve6ti2o | 2026-12-03 | Dated programme record; 440-check provenance (412 smoke + 28 register-links). |
| `docs/SCAN-QR-FIX.md` | Pr3eve6ti2o | 2026-12-02 | Dated fix record. |
| `docs/SEND-FLOW.md` | Pr3eve6ti2o | 2026-12-04 | Send-flow fix programme reference: the pre-fix send flow at `c631f65` (Lane E); fix lanes recorded in DECISIONS §59–§60. |
| `docs/SENDFIX-REPO-RESEARCH.md` | Pr3eve6ti2o | 2026-11-29 | Send-flow fix programme repo research: reference wallets for Send, fees and camera scan (Lane E); research only, nothing copied. |
| `docs/TOKEN-EVERYWHERE-PROGRAMME.md` | Pr3eve6ti2o | 2026-12-06 | Dated programme record. |
| `docs/TOKEN-VERIFY-PROGRAMME.md` | Pr3eve6ti2o | 2026-12-04 | Token-verify programme record: tokens verified by contract address, merged into token-gaps (7f12de4). |
| `docs/VALUE-PROPOSITION.md` | Pr3eve6ti2o | 2026-12-04 | Value proposition: README-rewrite wording (marketing-fix Lane 3), claims checked against the build. |
| `docs/adr/0011-e2e-root-base-build.md` | Pr3eve6ti2o | 2026-12-02 | ADR: E2E root-base build. |
| `docs/DOCUMENTATION.md` | Pr3eve6ti2o | 2026-12-05 | Documentation system (Diátaxis spine, context engineering, docs-as-code, checks); added 2026-11-29, bughunt fix-phase Lane D (docs). |
| `docs/STYLE-GUIDE.md` | Pr3eve6ti2o | 2026-12-02 | Bawa style guide (Google developer docs style, adapted to en-GB); added 2026-11-29, bughunt fix-phase Lane D (docs). |
| `docs/templates/tutorial.md` | Pr3eve6ti2o | 2026-11-29 | Tutorial template (evidence label, verified-at-commit, security note); added 2026-11-29, bughunt fix-phase Lane D (docs). |
| `docs/templates/how-to.md` | Pr3eve6ti2o | 2026-11-29 | How-to template (evidence label, verified-at-commit, security note); added 2026-11-29, bughunt fix-phase Lane D (docs). |
| `docs/templates/reference.md` | Pr3eve6ti2o | 2026-11-29 | Reference template (evidence label, verified-at-commit, security note); added 2026-11-29, bughunt fix-phase Lane D (docs). |
| `docs/templates/explanation.md` | Pr3eve6ti2o | 2026-11-29 | Explanation template (evidence label, verified-at-commit, security note); added 2026-11-29, bughunt fix-phase Lane D (docs). |

### Analysis, research and evidence (added 2026-12-01, Phase 4 Lane 4E)

These 7 live files had no row in the table.

| Doc | Owner | Last changed | Notes |
| --- | --- | --- | --- |
| `docs/BUNDLE-SONDA.md` | Pr3eve6ti2o | 2026-11-29 | Bundle analysis snapshot (2026-11-29, base 6d60fb53); dated figures, not current. |
| `docs/SECURITY-RESEARCH.md` | Pr3eve6ti2o | 2026-12-03 | Security research note (TonTradingBot leak, CI secret-scan gap — now closed). |
| `docs/CACHING-PATTERN.md` | Pr3eve6ti2o | 2026-12-03 | Caching pattern: history/token-balances/hero-total caches + service worker. |
| `docs/VELORADEX-QUOTE.md` | Pr3eve6ti2o | 2026-12-01 | VeloraDEX quote record (2026-11-29); Velora is wired into the swap UI. |
| `docs/SURVEY-L1-REGISTRY-REPORT.md` | Pr3eve6ti2o | 2026-12-01 | Survey L1 registry report (2026-11-29 snapshot; PulseChain API-base split done). |
| `docs/evidence/05-watch-only-pin-history.md` | Pr3eve6ti2o | 2026-11-30 | Evidence record: watch-only pin history. |
| `docs/evidence/agents-table-history.md` | Pr3eve6ti2o | 2026-11-30 | Evidence record: agents-table history. |

### Missing rows restored (added 2026-12-02, fix-audit-2 Lane B)

These 2 live files had no row in the table (second deep-audit finding M-21): `docs/CREDITS.md` was added 2026-11-29 by the survey follow-through and `docs/DEVELOPMENT-TIMELINE.md` by the second deep-audit programme merge (`e146f460`). The drift check (`find docs -name '*.md'` vs this file, CI `docs-checks`) lists both files when run — the check logic is correct; the rows were missed at landing time, not by the check.

| Doc | Owner | Last changed | Notes |
| --- | --- | --- | --- |
| `docs/CREDITS.md` | Pr3eve6ti2o | 2026-12-02 | Credits list for Bawa (survey 2026-11-29); linked from the root README. |
| `docs/DEVELOPMENT-TIMELINE.md` | Pr3eve6ti2o | 2026-12-05 | Development timeline (written companion to the in-app `/activity-timeline`); added by the second deep-audit programme merge `e146f460`. |

### Archive (adopt-proper side, 2026-11-20 programme work — kept as evidence, not live guidance)

| Doc | Owner | Last changed | Notes |
| --- | --- | --- | --- |
| `docs/archive/README.md` | Pr3eve6ti2o | 2026-12-04 | Archive index — frozen 2026-11-20 evidence map; corrections log for stale claims in frozen files. |
| `docs/archive/mainnet-gap-assessment.md` | Pr3eve6ti2o | 2026-12-03 | Archived mainnet gap assessment. |
| `docs/archive/archival-tags.md` | Pr3eve6ti2o | 2026-12-02 | Archived archival-tags record. |
| `docs/archive/branch-doc-status.md` | Pr3eve6ti2o | 2026-12-02 | Archived branch doc status. |
| `docs/archive/branch-audit.md` | Pr3eve6ti2o | 2026-12-02 | Archived branch audit. |
| `docs/archive/multibranch-report.md` | Pr3eve6ti2o | 2026-12-02 | Archived consolidated multi-branch audit report (2026-11-14): dependencies verified on every branch. |
| `docs/archive/bawa-env-rename-plan.md` | Pr3eve6ti2o | 2026-12-02 | Archived env rename plan. |
| `docs/archive/handoff-2026-11-10.md` | Pr3eve6ti2o | 2026-11-28 | Archived handoff note. |
| `docs/archive/lane-evidence-2026-11-20/README.md` | Pr3eve6ti2o | 2026-11-20 | Archived lane evidence index. |
| `docs/archive/lane-evidence-2026-11-20/report-b.md` | Pr3eve6ti2o | 2026-12-02 | Archived lane evidence report B. |
| `docs/archive/lane-d-diagrams-2026-11-20/AMENDMENT-2026-12-02.md` | Pr3eve6ti2o | 2026-12-02 | Archived lane D diagrams amendment (2026-12-02, fix-audit-3 C-M28): the 2026-11-20 diagram snapshots drifted from the live docs. |
| `docs/archive/lane-d-diagrams-2026-11-20/AUDIT.md` | Pr3eve6ti2o | 2026-11-20 | Archived lane D diagrams audit. |
| `docs/archive/web-verification-2026-11-20/README.md` | Pr3eve6ti2o | 2026-12-02 | Archived web verification index — frozen 2026-11-20 evidence. |
| `docs/archive/web-verification-2026-11-20/implementation-report.md` | Pr3eve6ti2o | 2026-11-20 | Archived web verification implementation report. |
| `docs/archive/web-verification-2026-11-20/rebuild-evidence.md` | Pr3eve6ti2o | 2026-12-02 | Archived web verification rebuild evidence. |
| `docs/archive/web-verification-2026-11-20/verify-a-build.md` | Pr3eve6ti2o | 2026-11-20 | Archived web verification: build. |
| `docs/archive/web-verification-2026-11-20/verify-b-derive.md` | Pr3eve6ti2o | 2026-11-20 | Archived web verification: derive. |
| `docs/archive/web-verification-2026-11-20/verify-c-addrs.md` | Pr3eve6ti2o | 2026-11-20 | Archived web verification: addresses. |
| `docs/archive/web-verification-2026-11-20/verify-d-balances.md` | Pr3eve6ti2o | 2026-11-20 | Archived web verification: balances. |
| `docs/archive/web-verification-2026-11-20/verify-e-sign.md` | Pr3eve6ti2o | 2026-12-02 | Archived web verification: signing. |
| `docs/archive/web-verification-2026-11-20/verify-f-secrets.md` | Pr3eve6ti2o | 2026-11-20 | Archived web verification: secrets. |
| `docs/archive/lane-f-layout-evidence-2026-11-20/README.md` | Pr3eve6ti2o | 2026-12-03 | Archived lane F layout evidence index. |
| `docs/archive/lane-f-layout-evidence-2026-11-20/DESIGN-SPEC.md` | Pr3eve6ti2o | 2026-12-02 | Archived lane F layout design spec. |
| `docs/archive/lane-f-layout-evidence-2026-11-20/sol-prompt-app-layout.md` | Pr3eve6ti2o | 2026-11-20 | Archived lane F Sol prompt: app layout. |
| `docs/archive/lane-f-layout-evidence-2026-11-20/sol-output-app-layout.md` | Pr3eve6ti2o | 2026-11-20 | Archived lane F Sol output: app layout. |
| `docs/archive/lane-f-layout-evidence-2026-11-20/sol-prompt-sidebar-nav.md` | Pr3eve6ti2o | 2026-11-20 | Archived lane F Sol prompt: sidebar nav. |
| `docs/archive/lane-f-layout-evidence-2026-11-20/sol-output-sidebar-nav.md` | Pr3eve6ti2o | 2026-11-20 | Archived lane F Sol output: sidebar nav. |
| `docs/archive/lane-f-layout-evidence-2026-11-20/sol-prompt-design-spec.md` | Pr3eve6ti2o | 2026-11-20 | Archived lane F Sol prompt: design spec. |
| `docs/archive/lane-f-layout-evidence-2026-11-20/sol-output-design-spec.md` | Pr3eve6ti2o | 2026-11-20 | Archived lane F Sol output: design spec. |
| `docs/archive/programme-reports-2026-11-20/ORG-FINALISATION.md` | Pr3eve6ti2o | 2026-12-03 | Archived programme report: org finalisation. |
| `docs/archive/programme-reports-2026-11-20/MULTICHAIN-ASSESSMENT.md` | Pr3eve6ti2o | 2026-11-20 | Archived programme report: multichain assessment. |
| `docs/archive/programme-reports-2026-11-20/FINAL-REPORT.md` | Pr3eve6ti2o | 2026-12-02 | Archived programme final report. |
| `docs/archive/programme-reports-2026-11-20/LANE-C-REPORT.md` | Pr3eve6ti2o | 2026-11-20 | Archived programme report: lane C. |
| `docs/archive/programme-reports-2026-11-20/DIAGNOSTICS.md` | Pr3eve6ti2o | 2026-12-03 | Archived programme diagnostics. |
| `docs/archive/lane-d-diagrams-2026-11-20/chain-support-overview-diagram-3.mmd` | Pr3eve6ti2o | 2026-12-02 | Archived lane D diagrams: chain support overview diagram 3 (frozen 2026-11-20). |
| `docs/archive/lane-d-diagrams-2026-11-20/chain-support-overview-diagram-3.svg` | Pr3eve6ti2o | 2026-12-02 | Archived lane D diagrams: chain support overview diagram 3 — SVG render (frozen 2026-11-20). |
| `docs/archive/lane-d-diagrams-2026-11-20/one-prompt-wallet-build-workflow-diagram-4.mmd` | Pr3eve6ti2o | 2026-11-20 | Archived lane D diagrams: one prompt wallet build workflow diagram 4 (frozen 2026-11-20). |
| `docs/archive/lane-d-diagrams-2026-11-20/one-prompt-wallet-build-workflow-diagram-4.svg` | Pr3eve6ti2o | 2026-12-02 | Archived lane D diagrams: one prompt wallet build workflow diagram 4 — SVG render (frozen 2026-11-20). |
| `docs/archive/lane-d-diagrams-2026-11-20/repository-architecture-diagram-1.mmd` | Pr3eve6ti2o | 2026-12-02 | Archived lane D diagrams: repository architecture diagram 1 (frozen 2026-11-20). |
| `docs/archive/lane-d-diagrams-2026-11-20/repository-architecture-diagram-1.svg` | Pr3eve6ti2o | 2026-12-02 | Archived lane D diagrams: repository architecture diagram 1 — SVG render (frozen 2026-11-20). |
| `docs/archive/lane-d-diagrams-2026-11-20/verify-diagrams.py` | Pr3eve6ti2o | 2026-12-03 | Archived lane D diagrams: verify diagrams (frozen 2026-11-20). |
| `docs/archive/lane-d-diagrams-2026-11-20/web-wallet-components-diagram-2.mmd` | Pr3eve6ti2o | 2026-12-02 | Archived lane D diagrams: web wallet components diagram 2 (frozen 2026-11-20). |
| `docs/archive/lane-d-diagrams-2026-11-20/web-wallet-components-diagram-2.svg` | Pr3eve6ti2o | 2026-12-02 | Archived lane D diagrams: web wallet components diagram 2 — SVG render (frozen 2026-11-20). |
| `docs/archive/lane-evidence-2026-11-20/evidence/el-10.json` | Pr3eve6ti2o | 2026-11-20 | Archived record (frozen 2026-11-20). |
| `docs/archive/lane-evidence-2026-11-20/evidence/el-137.json` | Pr3eve6ti2o | 2026-11-20 | Archived record (frozen 2026-11-20). |
| `docs/archive/lane-evidence-2026-11-20/evidence/el-42161.json` | Pr3eve6ti2o | 2026-11-20 | Archived record (frozen 2026-11-20). |
| `docs/archive/lane-evidence-2026-11-20/evidence/el-43114.json` | Pr3eve6ti2o | 2026-12-02 | Archived record (frozen 2026-11-20). |
| `docs/archive/lane-evidence-2026-11-20/evidence/el-56.json` | Pr3eve6ti2o | 2026-11-20 | Archived record (frozen 2026-11-20). |
| `docs/archive/lane-evidence-2026-11-20/evidence/el-8453.json` | Pr3eve6ti2o | 2026-11-20 | Archived record (frozen 2026-11-20). |
| `docs/archive/lane-evidence-2026-11-20/evidence/probe-2026-11-20.jsonl` | Pr3eve6ti2o | 2026-12-02 | Archived record (frozen 2026-11-20). |
| `docs/archive/lane-evidence-2026-11-20/evidence/wc-registry-extract.json` | Pr3eve6ti2o | 2026-11-20 | Archived record (frozen 2026-11-20). |
| `docs/archive/lane-evidence-2026-11-20/run-log-a.jsonl` | Pr3eve6ti2o | 2026-11-20 | Archived lane evidence: run log a (frozen 2026-11-20). |
| `docs/archive/lane-evidence-2026-11-20/run-log-b.jsonl` | Pr3eve6ti2o | 2026-11-20 | Archived lane evidence: run log b (frozen 2026-11-20). |
| `docs/archive/lane-evidence-2026-11-20/run-log-c.jsonl` | Pr3eve6ti2o | 2026-12-02 | Archived lane evidence: run log c (frozen 2026-11-20). |
| `docs/archive/lane-evidence-2026-11-20/run-log-d.jsonl` | Pr3eve6ti2o | 2026-11-20 | Archived lane evidence: run log d (frozen 2026-11-20). |
| `docs/archive/lane-evidence-2026-11-20/run-log-e.jsonl` | Pr3eve6ti2o | 2026-11-20 | Archived lane evidence: run log e (frozen 2026-11-20). |
| `docs/archive/lane-f-layout-evidence-2026-11-20/RUN-LOG.jsonl` | Pr3eve6ti2o | 2026-12-02 | Archived lane F layout evidence: RUN LOG (frozen 2026-11-20). |
| `docs/archive/lane-f-layout-evidence-2026-11-20/after-create-1440.json` | Pr3eve6ti2o | 2026-11-20 | Archived lane F layout evidence: after create 1440 (frozen 2026-11-20). |
| `docs/archive/lane-f-layout-evidence-2026-11-20/after-create-1440.png` | Pr3eve6ti2o | 2026-11-20 | Archived lane F layout evidence: after create 1440 (frozen 2026-11-20). |
| `docs/archive/lane-f-layout-evidence-2026-11-20/after-create-390.json` | Pr3eve6ti2o | 2026-11-20 | Archived lane F layout evidence: after create 390 (frozen 2026-11-20). |
| `docs/archive/lane-f-layout-evidence-2026-11-20/after-create-390.png` | Pr3eve6ti2o | 2026-11-20 | Archived lane F layout evidence: after create 390 (frozen 2026-11-20). |
| `docs/archive/lane-f-layout-evidence-2026-11-20/after-dash-1440.json` | Pr3eve6ti2o | 2026-11-20 | Archived lane F layout evidence: after dash 1440 (frozen 2026-11-20). |
| `docs/archive/lane-f-layout-evidence-2026-11-20/after-dash-1440.png` | Pr3eve6ti2o | 2026-11-20 | Archived lane F layout evidence: after dash 1440 (frozen 2026-11-20). |
| `docs/archive/lane-f-layout-evidence-2026-11-20/after-home-1440.json` | Pr3eve6ti2o | 2026-11-20 | Archived lane F layout evidence: after home 1440 (frozen 2026-11-20). |
| `docs/archive/lane-f-layout-evidence-2026-11-20/after-home-1440.png` | Pr3eve6ti2o | 2026-11-20 | Archived lane F layout evidence: after home 1440 (frozen 2026-11-20). |
| `docs/archive/lane-f-layout-evidence-2026-11-20/after-home-390-more.json` | Pr3eve6ti2o | 2026-11-20 | Archived lane F layout evidence: after home 390 more (frozen 2026-11-20). |
| `docs/archive/lane-f-layout-evidence-2026-11-20/after-home-390-more.png` | Pr3eve6ti2o | 2026-11-20 | Archived lane F layout evidence: after home 390 more (frozen 2026-11-20). |
| `docs/archive/lane-f-layout-evidence-2026-11-20/after-home-390.json` | Pr3eve6ti2o | 2026-11-20 | Archived lane F layout evidence: after home 390 (frozen 2026-11-20). |
| `docs/archive/lane-f-layout-evidence-2026-11-20/after-home-390.png` | Pr3eve6ti2o | 2026-11-20 | Archived lane F layout evidence: after home 390 (frozen 2026-11-20). |
| `docs/archive/lane-f-layout-evidence-2026-11-20/after-track-1440.json` | Pr3eve6ti2o | 2026-11-20 | Archived lane F layout evidence: after track 1440 (frozen 2026-11-20). |
| `docs/archive/lane-f-layout-evidence-2026-11-20/after-track-1440.png` | Pr3eve6ti2o | 2026-11-20 | Archived lane F layout evidence: after track 1440 (frozen 2026-11-20). |
| `docs/archive/lane-f-layout-evidence-2026-11-20/after-track-390.json` | Pr3eve6ti2o | 2026-11-20 | Archived lane F layout evidence: after track 390 (frozen 2026-11-20). |
| `docs/archive/lane-f-layout-evidence-2026-11-20/after-track-390.png` | Pr3eve6ti2o | 2026-11-20 | Archived lane F layout evidence: after track 390 (frozen 2026-11-20). |
| `docs/archive/lane-f-layout-evidence-2026-11-20/after-welcome-1440.json` | Pr3eve6ti2o | 2026-11-20 | Archived lane F layout evidence: after welcome 1440 (frozen 2026-11-20). |
| `docs/archive/lane-f-layout-evidence-2026-11-20/after-welcome-1440.png` | Pr3eve6ti2o | 2026-11-20 | Archived lane F layout evidence: after welcome 1440 (frozen 2026-11-20). |
| `docs/archive/lane-f-layout-evidence-2026-11-20/after-welcome-390-more.json` | Pr3eve6ti2o | 2026-11-20 | Archived lane F layout evidence: after welcome 390 more (frozen 2026-11-20). |
| `docs/archive/lane-f-layout-evidence-2026-11-20/after-welcome-390-more.png` | Pr3eve6ti2o | 2026-11-20 | Archived lane F layout evidence: after welcome 390 more (frozen 2026-11-20). |
| `docs/archive/lane-f-layout-evidence-2026-11-20/after-welcome-390.json` | Pr3eve6ti2o | 2026-11-20 | Archived lane F layout evidence: after welcome 390 (frozen 2026-11-20). |
| `docs/archive/lane-f-layout-evidence-2026-11-20/after-welcome-390.png` | Pr3eve6ti2o | 2026-11-20 | Archived lane F layout evidence: after welcome 390 (frozen 2026-11-20). |
| `docs/archive/lane-f-layout-evidence-2026-11-20/baseline-build.log` | Pr3eve6ti2o | 2026-11-20 | Archived lane F layout evidence: baseline build (frozen 2026-11-20). Held .log — state noted only, never corrected (see docs/archive/README.md). |
| `docs/archive/lane-f-layout-evidence-2026-11-20/baseline-create-1440.json` | Pr3eve6ti2o | 2026-11-20 | Archived lane F layout evidence: baseline create 1440 (frozen 2026-11-20). |
| `docs/archive/lane-f-layout-evidence-2026-11-20/baseline-create-1440.png` | Pr3eve6ti2o | 2026-11-20 | Archived lane F layout evidence: baseline create 1440 (frozen 2026-11-20). |
| `docs/archive/lane-f-layout-evidence-2026-11-20/baseline-home-1440.json` | Pr3eve6ti2o | 2026-11-20 | Archived lane F layout evidence: baseline home 1440 (frozen 2026-11-20). |
| `docs/archive/lane-f-layout-evidence-2026-11-20/baseline-home-1440.log` | Pr3eve6ti2o | 2026-11-20 | Archived lane F layout evidence: baseline home 1440 (frozen 2026-11-20). Held .log — state noted only, never corrected (see docs/archive/README.md). |
| `docs/archive/lane-f-layout-evidence-2026-11-20/baseline-home-1440.png` | Pr3eve6ti2o | 2026-11-20 | Archived lane F layout evidence: baseline home 1440 (frozen 2026-11-20). |
| `docs/archive/lane-f-layout-evidence-2026-11-20/baseline-home-390.json` | Pr3eve6ti2o | 2026-11-20 | Archived lane F layout evidence: baseline home 390 (frozen 2026-11-20). |
| `docs/archive/lane-f-layout-evidence-2026-11-20/baseline-home-390.png` | Pr3eve6ti2o | 2026-11-20 | Archived lane F layout evidence: baseline home 390 (frozen 2026-11-20). |
| `docs/archive/lane-f-layout-evidence-2026-11-20/baseline-npm-ci.log` | Pr3eve6ti2o | 2026-11-20 | Archived lane F layout evidence: baseline npm ci (frozen 2026-11-20). Held .log — state noted only, never corrected (see docs/archive/README.md). |
| `docs/archive/lane-f-layout-evidence-2026-11-20/baseline-track-1440.json` | Pr3eve6ti2o | 2026-11-20 | Archived lane F layout evidence: baseline track 1440 (frozen 2026-11-20). |
| `docs/archive/lane-f-layout-evidence-2026-11-20/baseline-track-1440.png` | Pr3eve6ti2o | 2026-11-20 | Archived lane F layout evidence: baseline track 1440 (frozen 2026-11-20). |
| `docs/archive/lane-f-layout-evidence-2026-11-20/build-2.log` | Pr3eve6ti2o | 2026-11-20 | Archived lane F layout evidence: build 2 (frozen 2026-11-20). Held .log — state noted only, never corrected (see docs/archive/README.md). |
| `docs/archive/lane-f-layout-evidence-2026-11-20/build-3.log` | Pr3eve6ti2o | 2026-11-20 | Archived lane F layout evidence: build 3 (frozen 2026-11-20). Held .log — state noted only, never corrected (see docs/archive/README.md). |
| `docs/archive/lane-f-layout-evidence-2026-11-20/build-4.log` | Pr3eve6ti2o | 2026-11-20 | Archived lane F layout evidence: build 4 (frozen 2026-11-20). Held .log — state noted only, never corrected (see docs/archive/README.md). |
| `docs/archive/lane-f-layout-evidence-2026-11-20/build-5.log` | Pr3eve6ti2o | 2026-11-20 | Archived lane F layout evidence: build 5 (frozen 2026-11-20). Held .log — state noted only, never corrected (see docs/archive/README.md). |
| `docs/archive/lane-f-layout-evidence-2026-11-20/build-6.log` | Pr3eve6ti2o | 2026-11-20 | Archived lane F layout evidence: build 6 (frozen 2026-11-20). Held .log — state noted only, never corrected (see docs/archive/README.md). |
| `docs/archive/lane-f-layout-evidence-2026-11-20/cdp-check.mjs` | Pr3eve6ti2o | 2026-11-20 | Archived lane F layout evidence: cdp check (frozen 2026-11-20). |
| `docs/archive/lane-f-layout-evidence-2026-11-20/chrome2.log` | Pr3eve6ti2o | 2026-11-20 | Archived lane F layout evidence: chrome2 (frozen 2026-11-20). Held .log — state noted only, never corrected (see docs/archive/README.md). |
| `docs/archive/lane-f-layout-evidence-2026-11-20/pinggy.log` | Pr3eve6ti2o | 2026-11-20 | Archived lane F layout evidence: pinggy (frozen 2026-11-20). Held .log — state noted only, never corrected (see docs/archive/README.md). |
| `docs/archive/lane-f-layout-evidence-2026-11-20/probe-create.mjs` | Pr3eve6ti2o | 2026-11-20 | Archived lane F layout evidence: probe create (frozen 2026-11-20). |
| `docs/archive/lane-f-layout-evidence-2026-11-20/serve-baseline.log` | Pr3eve6ti2o | 2026-11-20 | Archived lane F layout evidence: serve baseline (frozen 2026-11-20). Held .log — state noted only, never corrected (see docs/archive/README.md). |
| `docs/archive/lane-f-layout-evidence-2026-11-20/serve.mjs` | Pr3eve6ti2o | 2026-11-20 | Archived lane F layout evidence: serve (frozen 2026-11-20). |
| `docs/archive/lane-f-layout-evidence-2026-11-20/sol-p01.log` | Pr3eve6ti2o | 2026-11-20 | Archived lane F layout evidence: sol p01 (frozen 2026-11-20). Held .log — state noted only, never corrected (see docs/archive/README.md). |
| `docs/archive/lane-f-layout-evidence-2026-11-20/sol-p02.log` | Pr3eve6ti2o | 2026-11-20 | Archived lane F layout evidence: sol p02 (frozen 2026-11-20). Held .log — state noted only, never corrected (see docs/archive/README.md). |
| `docs/archive/lane-f-layout-evidence-2026-11-20/sol-p03.log` | Pr3eve6ti2o | 2026-11-20 | Archived lane F layout evidence: sol p03 (frozen 2026-11-20). Held .log — state noted only, never corrected (see docs/archive/README.md). |
| `docs/archive/lane-f-layout-evidence-2026-11-20/typecheck-1.log` | Pr3eve6ti2o | 2026-11-20 | Archived lane F layout evidence: typecheck 1 (frozen 2026-11-20). Held .log — state noted only, never corrected (see docs/archive/README.md). |
| `docs/archive/lane-f-layout-evidence-2026-11-20/typecheck-2.log` | Pr3eve6ti2o | 2026-11-20 | Archived lane F layout evidence: typecheck 2 (frozen 2026-11-20). Held .log — state noted only, never corrected (see docs/archive/README.md). |
| `docs/archive/lane-f-layout-evidence-2026-11-20/typecheck-3.log` | Pr3eve6ti2o | 2026-11-20 | Archived lane F layout evidence: typecheck 3 (frozen 2026-11-20). Held .log — state noted only, never corrected (see docs/archive/README.md). |
| `docs/archive/lane-f-layout-evidence-2026-11-20/typecheck-4.log` | Pr3eve6ti2o | 2026-11-20 | Archived lane F layout evidence: typecheck 4 (frozen 2026-11-20). Held .log — state noted only, never corrected (see docs/archive/README.md). |
| `docs/archive/lane-f-layout-evidence-2026-11-20/vitest-1.log` | Pr3eve6ti2o | 2026-11-20 | Archived lane F layout evidence: vitest 1 (frozen 2026-11-20). Held .log — state noted only, never corrected (see docs/archive/README.md). |
| `docs/archive/lane-f-layout-evidence-2026-11-20/vitest-2.log` | Pr3eve6ti2o | 2026-11-20 | Archived lane F layout evidence: vitest 2 (frozen 2026-11-20). Held .log — state noted only, never corrected (see docs/archive/README.md). |
| `docs/archive/lane-f-layout-evidence-2026-11-20/vitest-3.log` | Pr3eve6ti2o | 2026-11-20 | Archived lane F layout evidence: vitest 3 (frozen 2026-11-20). Held .log — state noted only, never corrected (see docs/archive/README.md). |
| `docs/archive/lane-f-layout-evidence-2026-11-20/vitest-4.log` | Pr3eve6ti2o | 2026-11-20 | Archived lane F layout evidence: vitest 4 (frozen 2026-11-20). Held .log — state noted only, never corrected (see docs/archive/README.md). |
| `docs/archive/lane-f-layout-evidence-2026-11-20/vitest-dash-2.log` | Pr3eve6ti2o | 2026-11-20 | Archived lane F layout evidence: vitest dash 2 (frozen 2026-11-20). Held .log — state noted only, never corrected (see docs/archive/README.md). |

### Out of this lane's scope (named so nobody re-invents them)

- `docs/02-chains/README.md` and `docs/12-chain-registry-and-assets/README.md`
 — P4 (registry and pin table).
- `apps/web/src/engine/confirmation-policy.md` — P3 (engine).
