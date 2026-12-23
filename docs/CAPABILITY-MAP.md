# Bawa capability map

> **Current state (2026-12-16):** 95 chains supported, 94 balance-verified,
> 34 history-verified, 33 payable, 69 offline-signing chains, EVM Send
> broadcast plus STON.fi TON swap broadcast, 56 devnet chains, registry
> export 95 chains / 191 RPC endpoints / 56 testnets / 23 tokens,
> pre-send simulation verified 17/22. Counts are as declared in the
> registry/code, not live-verified per chain. The root README states the
> same counts; the tables below are the per-chain, per-operation record
> behind them. Dated measurement snapshots that used to stack at the top
> of this file were removed on 2026-12-16 so stale figures are not read
> as current; the decision history is in [DECISIONS.md](DECISIONS.md).

- **Repository:** `Pr3eve6ti2o/bawa`
- **Audited base:** `e493720` on `panel-rebuild/adopt-proper`; documentation refresh on `panel-rebuild/org-docs`. The earlier working-copy pin `85b8d47` is historical.
- **Audit date:** 2026-11-20 refresh, verified first-hand; original audit dated 2026-11-14.
- **Lane:** D1 (audit + capability map), Bawa DX transformation re-dispatch.
- **Method:** first-hand inspection on the VM via boxd (repo tree, `docs/`, `tools/`, `scripts/`, `ai/`, `registry/`, `apps/`, `templates/`, `tests/`, CI workflows, all 5 branch worktrees), then 4 gpt-6.1-sol (API 2, max reasoning) drafting calls; every factual claim below was checked against the actual file on the VM by the lane before assembly. No test suite was executed in this lane, so no test is claimed passed in this run — "IMPLEMENTED_AND_VERIFIED" below rests on supplied historical/CI evidence, scoped as stated.
- **Scope note (standing rule):** a guide or blueprint is not an implementation. A passing generator test does not verify custody, recovery, signing, broadcast, transaction construction or mainnet readiness.
- **Launcher:** `tools/bawa_cli.py` exists on this branch. It provides five main options, Create an HD wallet; Create or Configure a Watch-Only Wallet; Build a Cryptocurrency Wallet Application; Build Cryptocurrency Tools; Security, Recovery and Development, plus `0. Exit`. "Direct" launcher relevance below means direct reuse through this existing launcher, not a proposed integration.

## Who this map is for

This map is for a reader who needs the honest capability picture of the Bawa repository — what the engine, the mainnet tooling, the web and Android starters, the one-prompt builder and the documentation can actually do, and what they cannot. After reading it you will be able to state the capability of each area with its evidence label, find the mainnet-readiness gap, read the honest list of what is not implemented or verified, and use the appendices to check discrepancies and the audit method.

**How to read the dated blocks.** The front matter above is a series of dated update blocks, newest first (2026-12-05 at the top, 2026-11-20 at the bottom). Each block states the gates at one tip and leaves the older blocks as the dated record. The figures at the top are the gates at main `1f8bcb64`; the live bundle is now `index-BXoaQnSf.js` at main `5937f5d4` (see the task note — verify against the live state before relying on a figure here). A guide or blueprint is not an implementation, and `IMPLEMENTED_AND_VERIFIED` is limited to the checks stated.

**Prerequisites.** Familiarity with the repository layout and the evidence labels in AGENTS.md §5 (this file does not define a separate status vocabulary).

## Terminology

- **IMPLEMENTED_AND_VERIFIED:** demonstrated by inspected files or a recorded test/build run, within the stated scope only. It never extends a repository observation into proof of network operation.
- **DOCUMENTED_NOT_TESTED:** written in a guide or draft, with no execution evidence behind it.
- **Capability map:** this document — an audit of what the repository can do, area by area, with evidence labels and an honest list of what is not implemented or verified.
- **Mainnet readiness gap:** the difference between the mainnet-first intent and the actual state (§8).
- **Dated record:** an older update block left unchanged so the history of a claim can be checked. A dated record is evidence of what was true at its date, not a live statement.

## Labels used in this map

In this section you will learn the evidence labels this map uses — they follow AGENTS.md §5, and this file defines no separate vocabulary.

Evidence labels follow AGENTS.md §5; this file does not define a separate status vocabulary.

**Scope.** This map covers the HD wallet engine and native-asset mainnet tooling in `Pr3eve6ti2o/bawa` on `panel-rebuild/org-docs`, based on `panel-rebuild/adopt-proper` at `e493720`. The `85b8d47` pin belongs to the historical 2026-11-14 audit. A guide or blueprint is not an implementation. Evidence now includes first-hand verification on 2026-11-20, including executed web Vitest and `tools/hdwallet-gen` `npm test` runs, alongside explicitly dated historical records. `IMPLEMENTED_AND_VERIFIED` is limited to the checks stated; it does not imply complete browser integration or establish Android's executed passing count. `tools/bawa_cli.py` exists: "direct" launcher relevance means direct reuse via that launcher.

Next: the HD wallet engine.

## 1. HD wallet engine (Trust Wallet Core 4.9.3)

In this section you will learn the capability of the HD wallet engine, Trust Wallet Core 4.9.3, with its evidence.

**CI context:** `.github/workflows/ci.yml` syntax-checks the engine JS, runs the hdwallet package’s `test/smoke.test.js` and `test/register-links.test.js`, checks TTY refusal, and runs the Python tests cited below. Supplied CI history: 51 runs; latest at `27ff384` passed on 2026-11-13—not an asserted pass at this refresh's base `e493720`.

- **Generation — IMPLEMENTED_AND_VERIFIED.** `tools/hdwallet-gen/generate.js`; dependency pinned by `tools/hdwallet-gen/package.json`: Trust Wallet Core 4.9.3 WASM, 24-word BIP-39, empty passphrase. Fixed paths: BTC `m/84'/0'/0'/0/i`, ETH `m/44'/60'/0'/0/i`, TRX `m/44'/195'/0'/0/i`, TON `m/44'/607'/0'`. Public-only stdout; live generation requires a controlling terminal.
 **Tests/CI:** Package smoke/register-links run in CI; generator TTY refusal is explicitly asserted there. No interactive generation result was supplied for this lane.
 Launcher relevance: Direct invocation is available, subject to the controlling-terminal requirement.

- **BTC/ETH/TRX watch-only deposit derivation — IMPLEMENTED_AND_VERIFIED.** `tools/hdwallet-gen/derive.js`: xpub-to-address derivation; no private input.
 **Tests/CI:** `test/differential_test.py` uses independent `bip-utils` reference coverage for BTC/ETH/TRX indices 0/1; CI runs it.
 Launcher relevance: Direct reuse with validated public xpubs.

- **BTC change derivation — UNVERIFIED.** `tools/hdwallet-gen/derive.js` also implements `btc-change`, path `m/84'/0'/0'/1/i`.
 **Tests/CI:** CI syntax-checks the file; supplied differential-test evidence does not establish change-branch coverage.
 Launcher relevance: Direct reuse is possible; change-branch behavioral validation remains AI-guided work.

- **TON watch-only derivation — IMPLEMENTED_AND_VERIFIED.** `tools/hdwallet-gen/derive-ton.js`: 64-hex Ed25519 public key to one Wallet V4 R2 address, workchain 0, wallet ID 698983191. No TON xpub and no index.
 **Tests/CI:** `test/ton-watch-only-vectors.test.js` exists, but no executed result is supplied and it is not among the stated CI test runs; CI syntax-checks the implementation.
 Launcher relevance: Direct public-key derivation after validation; must not offer indexed TON deposits.

- **Persistent derivation daemon — UNVERIFIED.** `tools/hdwallet-gen/derive-daemon.js`: public-only JSONL derivation for BTC/ETH/TRX, branches 0/1.
 **Tests/CI:** CI syntax-checks it; no daemon-specific behavioral test file or package-suite coverage is established by the evidence.
 Launcher relevance: Direct daemon reuse; integration and behavioral validation remain AI-guided work.

- **Address comparison — UNVERIFIED.** `tools/hdwallet-gen/compare.js`: compares addresses from env-file xpubs; rejects private, bad-checksum and bad-version inputs before WASM.
 **Tests/CI:** CI syntax checks and package smoke/register-links exist, but compare-specific behavioral coverage is not supplied.
 Launcher relevance: Direct reuse of the existing comparison tool, with validation still required.

- **Extended-key validation/redaction — UNVERIFIED.** `tools/hdwallet-gen/extended-key.js`: pure shared validation and redaction used by the engine tools.
 **Tests/CI:** CI syntax checks and package tests exist; module-specific behavioral coverage is not established.
 Launcher relevance: Direct reuse through existing engine callers; a standalone interface would need AI-guided wiring.

- **Wallet orchestration — IMPLEMENTED_AND_VERIFIED.** `tools/make_wallet.py`: starts the generator, validates public JSON, verifies the encrypted recovery artifact, and writes public xpub/address config. AAD identifier `nova-shop-seed-v1`; `seed.enc.json` mode 0600; `secrets/` mode 0700.
 **Tests/CI:** `test/test_make_wallet.py`; CI runs it.
 Launcher relevance: Direct orchestration entry point, preserving generator terminal requirements.

- **Seed recovery — IMPLEMENTED_AND_VERIFIED.** `tools/decrypt_seed.py`: AES-256-GCM recovery, BIP-39 validation before return, mnemonic printed to the controlling terminal—not stdout by default.
 **Tests/CI:** `test/test_decrypt_seed.py`; CI runs it.
 Launcher relevance: Direct interactive recovery, preserving terminal-only output by default.

Next: the mainnet transaction tooling.

## 2. Mainnet transaction tooling (unsigned, signing, guards, fees)

In this section you will learn the capability of the mainnet transaction tooling: unsigned construction, signing, guards and fees.

**Send broadcast and funded execution now exist for EVM; swap execution also broadcasts signed STON.fi orders to TON mainnet.** The first live mainnet send succeeded 2026-11-29 (OP Mainnet, 0.000048964274351392 ETH, tx `0x51fb1b71026f6e562698839a7822ec92fd14999afa86f57460fb548afa682a05`, block 160,185,250 — see `docs/DECISIONS.md` §73). Send broadcast is implemented for EVM via the single Send tap; the non-EVM Send adapters still cannot broadcast, STON.fi swap orders broadcast to TON mainnet, and nothing auto-sends. The `tools/mainnet-*` helpers below remain unsigned/local-signing only.

**Test provenance:** The 37 `tests/*.mjs` files are **run by CI** (the `root-tests` job runs `node --test tests/*.test.mjs`, added Phase 4 Lane 4D). (Correction 2026-12-01, Phase 4 Lane 4E: count only — 32 files at p1-merged; the 'not run by CI' half still holds on this branch. Merge update 2026-12-01: 34 files; `root-tests` runs them. Merge update 2026-12-02, fix-audit-2 Lane A: 36 files, counted first-hand at main `0a1963f2`. Merge update 2026-12-02, fix-audit-3 Lane B: 37 files, counted first-hand at the fix-audit-3-b tip.) The named suites are `tests/mainnet-unsigned-tx.test.mjs`, `tests/mainnet-signing.test.mjs`, `tests/mainnet-guards.test.mjs` and `tests/mainnet-fees.test.mjs` (verified first-hand from the `tests/` listing); their counts are counted `test()` declarations, not executed results. The H9 baseline was 130 checks, 0 fail at `0b2aa295`; that is historical evidence, and its “no transaction construction/signing” statement predates the T33/T35 modules. The current engine suite is 455 checks, 0 fail (427 smoke + 28 register-links, re-run 2026-12-02 at the fix-audit-3-b tip, fix-audit-3 Lane B; was 440 at `2675504a`, README proof strip, verified 2026-11-24).

- **Unsigned native-asset builders — UNVERIFIED.** `tools/mainnet-tx/unsigned-tx.mjs`: offline, public-input-only BTC P2WPKH, ETH legacy/EIP-1559, TRON TransferContract and TON V4 R2 construction. No network, signing or broadcast; broadcast/send/token/contract stubs always throw.
 **Tests/CI:** `mainnet-unsigned-tx` suite in `tests/*.mjs`—24 declarations, run by CI (`root-tests`). `test/test_unsigned_serialization.py` also exists; no executed result or stated CI run is supplied.
 Launcher relevance: Direct module reuse for unsigned native-asset construction only; validation/integration remain AI-guided work.

- **Local signing — UNVERIFIED.** `tools/mainnet-signing/local-signing.mjs`: local signing inside T25 isolation with temporary unfunded credentials; independent signature-verification code and an 11-check, fail-closed pre-broadcast checklist. No network import/call or broadcast path.
 **Tests/CI:** `mainnet-signing` suite in `tests/*.mjs`—28 declarations, run by CI (`root-tests`); no supplied executed result.
 Launcher relevance: AI-guided, T25-isolated, temporary-unfunded work only. Stop before broadcasting; M-35 execution is not authorised.

- **Mainnet guards — UNVERIFIED.** `tools/mainnet-guards/mainnet-guards.mjs`: output secret redaction; no-broadcast gate allowing read-only operations and restricted local signing; three-pass credential wipe plus `verifyNoCopies` sweep.
 **Tests/CI:** `mainnet-guards` suite in `tests/*.mjs`—32 declarations, run by CI (`root-tests`); no supplied executed result.
 Launcher relevance: Direct guard-module reuse is possible; behavioral validation is still AI-guided work, not a proven safety guarantee.

- **Read-only fee quotes — UNVERIFIED.** `tools/mainnet-fees/fees.mjs`: BTC/ETH/TRON/TON quotes using BigInt atomic units and built-in fetch only. BTC requires both mempool.space and blockstream.info; disagreement fails closed.
 **Tests/CI:** `mainnet-fees` suite in `tests/*.mjs`—30 declarations, run by CI (`root-tests`); no supplied executed result.
 Launcher relevance: Direct read-only module reuse; external endpoint availability and live quote behaviour remain unverified.

- **M-35 rehearsal procedure — DOCUMENTED_NOT_TESTED.** `docs/mainnet/M35-REHEARSAL-PROCEDURE.md` is a **DRAFT for review only**, not an implemented or authorised rehearsal.
 **Tests/CI:** No rehearsal-execution test result or CI execution is supplied.
 Launcher relevance: Must route to AI-guided review/planning, not execution.

- **M-35 funding and authorisation — EXTERNALLY_DEPENDENT.** Supplied status for the rehearsal draft: owner declined funding on 2026-11-13; all four rehearsal addresses are retired and isolated credentials destroyed.
 **Tests/CI:** External owner decisions are not CI-testable; no funded-execution result is supplied.
 Launcher relevance: AI-guided coordination only; owner funding and authorisation cannot be supplied by the launcher.

- **Broadcast/send capability.** `tools/mainnet-tx/unsigned-tx.mjs` has throwing stubs; `tools/mainnet-signing/local-signing.mjs` has no broadcast/network path. One mainnet transaction has been broadcast from this repo's web wallet (the 2026-11-29 live send above); the `tools/mainnet-*` helpers themselves still have no broadcast path.
 **Tests/CI:** The unsigned/signing suites above are outside CI; specific stub-test coverage is not supplied.
 Launcher relevance: Must remain unavailable as a direct action; future implementation requires AI-guided work and external authorisation.

Next: the web starter.

## 3. Web starter (apps/web)

In this section you will learn the capability of the web starter.

*Scope: `Pr3eve6ti2o/bawa`, working copy at `e493720` (2026-11-20 refresh; the `85b8d47` pin was the 2026-11-14 audit). Tested labels below refer to recorded, limited verification—not tests run in this lane.*

- **IMPLEMENTED_AND_VERIFIED — starter build/unit/HTTP scope only.** Source: `apps/web/`; overview: `apps/web/README.md`. Stack: React **19.2.7**, Vite **8.3.8**, TypeScript **5.9.3**, Tailwind **4.2.4**, Vitest **4.1.12**, wallet-core **4.9.3**. Vendored token-ui supplies UI components only; provenance and exclusions are in §6.
- The documented 14-screen inventory (`docs/14-wallet-app-implementation/README.md`, §5.1) covers welcome, create, import, dashboard, asset list/detail, send, receive, transaction history/detail, network selection, wallet management, security settings and mnemonic backup. Screen inventory does **not** establish functional sending or transaction history.
- **Recorded verification (2026-11-20):** The web starter's Vitest suite executed **457 tests in 40 test files**, all passed, **exit 0**. `templates/web/UPSTREAM.md`'s **2026-11-10** results remain historical: `tsc --noEmit` exit 0; `vitest run` **25/25**; `vite build` exit 0; `vite preview` served `/` and `/wallet-core.wasm` with HTTP 200. That 25/25 record is not the current executed count. Typecheck and build also passed in the 2026-11-20 quality-gates run (`web-typecheck` PASS, `web-build` PASS).

- **UNVERIFIED — browser execution of the boundary/integration.** `apps/web/src/engine/boundary.ts` implements validation before WASM, including R-01 point validation in pure BigInt. `apps/web/scripts/copy-wasm.mjs` supplies WASM to `apps/web/public/` as an explicit build/dev step (the `prebuild` / `predev` hooks are inert under `ignore-scripts=true` and were removed 2026-12-02); WASM is never committed. The recorded asset-delivery checks do not establish browser engine execution or interactive wallet behaviour. Live previews have been served and screenshot-checked at desktop and phone widths; that is preview/UI evidence, not complete verification of the browser boundary or network integration.

- **IMPLEMENTED_AND_VERIFIED — served-browser preview/screenshot checks only.** Live previews of the web starter have been served and screenshot-checked at desktop and phone widths. This is preview/UI evidence, not complete verification of the browser boundary or network integration.

- **IMPLEMENTED_AND_VERIFIED — live-browser balance/history execution (read-only scope).** Read-only `getBalance` and `getHistory` adapters are verified in Node and have since been exercised in a real browser against the production build (dashboard 44-row counts, `docs/DECISIONS.md` §47).

- **Registry-listed gaps — seven missing, partial or unverified items.** As read on **2026-11-20**, `registry/profiles.json`, profile `web-wallet`, lists: broadcast; TON fee-quote (send preview reports unavailable; signing still works with a seqno); TON post-sign verification (partial only: no-error + 32-byte hash + BOC magic, no BOC re-parse); prices; auto-lock timer (lock screen exists; inactivity timer not built); on-device derivation (web has no on-device concept — derivation is in-browser WASM). Send, sign, balances and transaction history are **no longer registry-listed gaps**: offline signing exists in `apps/web/src/wallet/send.ts`, EVM broadcast is live (first mainnet send 2026-11-29), and read-only `getBalance`/`getHistory` adapters exist. (Correction 2026-12-02, fix-audit-3 Lane G: the live-browser balance/history run is removed from the missing list — §3's own IMPLEMENTED_AND_VERIFIED bullet above records it exercised in a real browser against the production build, dashboard 44-row counts, DECISIONS §47.)

- **Resolved test-count discrepancy (2026-11-20):** the first-hand Vitest run executed **457 tests in 40 test files**, all passed, exit 0. This replaces the conflicting 25 versus approximately 117 figures; the upstream 25/25 record remains historical evidence.

Next: the Android starter.

## 4. Android starter (apps/android)

In this section you will learn the capability of the Android starter.

- **IMPLEMENTED_AND_VERIFIED — watch-only starter scope only.** `apps/android` contains **14 watch-only Compose screens**, a watch-only ViewModel with **xpubs saved unencrypted in app-private SharedPreferences**, a lock that is **UI state only**, a pure-Kotlin extended-key validator and derivation-policy constants.
- Stack: Kotlin **1.9.22**, JVM **17**, Gradle wrapper **8.7**, AGP **8.2.2**, Compose BOM **2024.02.00**; compile/min/target SDK **35/33/35**; ZXing **3.5.3**, **QR display only**. Package `com.bawa.wallet`, version **0.1.0**.
- **Recorded verification:** `templates/android/UPSTREAM.md`: `./gradlew testDebugUnitTest` **17/17**; `./gradlew assembleDebug` exit 0, producing `app-debug.apk` (**52,456,212 bytes**). Emulator evidence exists in `docs/android-evidence.md`. **Not re-run here; this is not complete-wallet verification.**

- **DOCUMENTED_NOT_TESTED — Bawa’s 24-word ceremony.** The ceremony was rebuilt in documentation only; the supplied evidence does not identify its exact document path. The upstream WDK 12-word policy was **excluded**, not adopted. Policy constants likewise do not establish transaction-confirmation enforcement. WDK UI provenance and excluded engine code are detailed in §6.

- **Nine registry-listed gaps.** `registry/profiles.json`, `android-wallet`: on-device address derivation (AAR shipped 2026-11-28, Step 4 `f9f312b`; on-device execution verified Phase 1C); send; sign; broadcast; balances; prices; transaction history; on-device Add-button acceptance path; KVM-backed emulator verification.
- **Add-button acceptance path stays unimplemented.** `docs/android-evidence.md` explicitly records **NOT VERIFIED**: taps were swallowed under TCG emulation. Unit-test evidence does not establish this acceptance path.
- **EXTERNALLY_DEPENDENT — native engine artifact and KVM verification environment.** The starter has the 4.8.4 AAR (29,994,177 bytes, Step 4 `f9f312b`); on-device address derivation is verified (Phase 1C fixture gate PASSED on-device). No KVM-backed verification result is supplied.

- **Unresolved test-count discrepancy:** the repository records **17 tests**, but this lane counted **57 `@Test` annotations across five Kotlin test files**: `ConfirmationPolicyTest` 24, `DerivationPolicyTest` 7, `ExtendedKeyValidatorTest` 18, `WalletViewModelTest` 5, `ImportWalletAddButtonTest` 3. These are annotation counts, not confirmed executed/passing counts; **17 versus 57 is resolved**: Phase 1C ran the Android suite on-device (emulator AVD p1c), **267 tests, 0 failures**, and the annotation count is **295** `@Test` annotations (267 at p1-merged, first-hand count, §75 Lane 4's 226 was wrong, + 28 added by Phase 4 Lane 4C). (Correction 2026-12-01, Phase 4 Lane 4E; merge update 2026-12-01. Correction 2026-12-02, fix-audit-2 Lane A: the annotation count is now 318 `@Test` — 303 app + 15 core across 28 `*Test.kt` files at main `0a1963f2`, executed testDebugUnitTest 318/318 + testReleaseUnitTest 318/318, 0 failures. Correction 2026-12-03, final re-pin pass: the annotation count is now 381 `@Test` — 354 app + 27 core across 32 files at the merged fix-audit-3 tip `9a8c5477`, executed testDebugUnitTest 354/354 + testReleaseUnitTest 354/354 + core testDebugUnitTest 27/27 + testReleaseUnitTest 27/27, 0 failures.)

- **Toolchain support caveat:** AGP **8.2.2** does not officially support compileSdk **35**; that requires AGP **8.6.0+**. The recorded build proceeds via `android.suppressUnsupportedCompileSdk=35`. Kotlin **1.9.22**’s supported Gradle range tops out at **8.1.1**, while this repository uses **8.7**. A recorded successful build does not make this combination officially supported.

Next: the one-prompt builder.

## 5. One-prompt builder (scripts/ + ai/ + registry/)

In this section you will learn the capability of the one-prompt builder: the builder and verification tooling, the registry profiles, and the AI routing.

### Builder and verification tooling

| Item | Label | Evidence and limits |
|---|---|---|
| One-prompt workflow | **UNVERIFIED** | `scripts/build-wallet.mjs`: classify → generate through `scripts/generate-project.mjs` into gitignored `generated/<profile-id>` → verify → write JSON report. Never waits for input; ambiguous, unclassifiable or refused requests write a report and exit **2**. No end-to-end run result is supplied here. |
| Differentiated project generation | **UNVERIFIED** | `scripts/generate-project.mjs` generates per registry profile and copies `scripts/generate-templates/derive.mjs` and `scripts/generate-templates/verify.mjs`. `generated/` contains **seven profile directories from prior runs**; their presence does not prove complete or verified wallet products. |
| Pure request classifier | **IMPLEMENTED_AND_VERIFIED — reported unit-test scope** | `scripts/classify-request.mjs`; `tests/classifier.test.mjs` has **49 `test()` occurrences**. The supplied evidence calls it unit-tested but gives no execution result or confirmed passing count. Execution result now recorded (2026-11-29, Node v22.23.4, first-hand): `node --test tests/classifier.test.mjs` — 41 pass, 0 fail (8 suites). This does not verify the full builder or every routing refusal. |
| Quality gates and test runner | **UNVERIFIED** | `scripts/quality-gates.mjs`: lockfile pin check first, secret scan, verdict; supports `--skip-android`. scripts/run-test-suites.mjs (the former web-Vitest + Android-Gradle runner) was removed 2026-12-02 (Lane I); CI runs the web and Android suites as separate jobs. No gate verdict or runner result is supplied. |
| Supporting scripts | **UNVERIFIED** | `scripts/build-platforms.mjs`, `scripts/validate-registry.mjs`, `scripts/secret-scan.mjs`, `scripts/check-lockfiles.mjs`, `scripts/gate-verdict.mjs` exist. (scripts/setup.mjs was removed 2026-12-02, Lane I.) No execution evidence is supplied for these scripts. |
| Offline capability detection | **UNVERIFIED** | `ai/detect-capabilities.mjs`: read-only, offline toolchain capability check, exit **0/1**. No invocation result is supplied. |

### Registry profiles

Evidence: `registry/profiles.json`, `registry/capabilities.json`, `registry/engines.json`, `registry/ui.json`, `registry/schemas/`.

The six **DOCUMENTED_NOT_TESTED** profiles below have registry status `DOCUMENTED_NOT_TESTED`. (Correction 2026-12-01, docs-refresh Lane D: six, not five — the table listed five; the sixth is `multichain-extended-wallet`, added 2026-12-02 by fix-audit-2 Lane A.) The six **STARTER_IMPLEMENTED_AND_VERIFIED** profiles have registry status `STARTER_IMPLEMENTED_AND_VERIFIED`, **starter scope only**. Registry declarations and generated directories do not implement the missing products.

| Profile | Map label | Registry missing list |
|---|---|---|
| `hd-wallet-cli` | **DOCUMENTED_NOT_TESTED** | **6:** built CLI wallet product; send; sign; broadcast; confirmation-policy enforcement in code; any GUI. |
| `bitcoin-wallet` | **DOCUMENTED_NOT_TESTED** | **6:** built product; send; sign; broadcast; transaction construction; 6-confirmation enforcement in code (**policy only**). |
| `evm-wallet` | **DOCUMENTED_NOT_TESTED** | **7:** built product; generic EVM beyond ETH derivation; send; sign; broadcast; transaction construction; finality enforcement. |
| `multichain-wallet` | **DOCUMENTED_NOT_TESTED** | **6:** built integrated product; send; sign; broadcast; cross-chain transaction operation; confirmation enforcement. |
| `multichain-extended-wallet` | **DOCUMENTED_NOT_TESTED** | **6:** history for BNB Smart Chain (balance-only); fee-quote; plan-transfer; local-sign; verify-signature; broadcast for the non-EVM chains (SOL, LTC, DOGE) — the six EVM chains broadcast via the web wallet's EVM broadcast (live Send since 2026-11-29). |
| `watch-only-wallet` | **DOCUMENTED_NOT_TESTED** | **5:** built product/monitoring UI; balances; confirmation enforcement; TON (**excluded—no xpub**); any secret intake or signing (**excluded scope**, not a promise to add it). |
| `web-wallet` | **IMPLEMENTED_AND_VERIFIED — starter only** | **6:** broadcast for the BTC/TRX/TON adapters (EVM broadcast is implemented; the other adapters still throw); TON fee-quote; TON post-sign verification (partial only); fee estimator (price feed exists); live-browser balance/history run; on-device derivation (no web on-device concept). See §3. |
| `web-minimal-starter` | **IMPLEMENTED_AND_VERIFIED — starter only** | **6:** swap screen (no swap quotes in this template); price alerts; address book; multi-account management (Wallets screen); chains other than Ethereum; fee estimator (price feed exists). |
| `web-multichain-portfolio` | **IMPLEMENTED_AND_VERIFIED — starter only** | **8:** swap screen (no swap quotes in this template); price alerts; address book; multi-account management (Wallets screen); transaction history for bsc, opbnb, metis and fantom (no keyless indexer; balance-only); TON fee-quote; TON post-sign verification (partial only); fee estimator (price feed exists). |
| `web-merchant-receive` | **IMPLEMENTED_AND_VERIFIED — starter only** | **7:** send flow (no send path in this template); swap screen (no swap quotes in this template); price alerts; address book; multi-account management (Wallets screen); transaction history for bsc, opbnb, metis and fantom (no keyless indexer; balance-only); fee estimator (price feed exists). |
| `web-power-user` | **IMPLEMENTED_AND_VERIFIED — starter only** | **6:** broadcast for the BTC/TRX/TON adapters (EVM broadcast is implemented; the other adapters still throw); TON fee-quote; TON post-sign verification (partial only); fee estimator (price feed exists); live-browser balance/history run; on-device derivation (no web on-device concept). |
| `android-wallet` | **IMPLEMENTED_AND_VERIFIED — starter only** | **6:** wallet creation and backup (repository tools only); send; sign; broadcast; on-device Add-button acceptance path (NOT VERIFIED); KVM-backed emulator run (NOT VERIFIED). See §4. |

The listed gaps are unimplemented in their stated profile scope; external prerequisites and intentional exclusions remain distinct.

### AI routing

- **DOCUMENTED_NOT_TESTED — routing/refusal blueprint.** `ai/request-routing.md` maps the twelve registry profiles,CLI, Bitcoin, EVM, multichain, multichain-extended, watch-only, web and Android, plus web-minimal-starter, web-multichain-portfolio, web-merchant-receive and web-power-user,to `ai/prompts/create-*.md` (**twelve files**) and `ai/profiles/*.md` (**twelve files**). Documentation is not evidence of fully implemented or end-to-end-tested AI routing.
- Documented refusals cover mainnet without separate approval; swaps/staking/bridges; signing/broadcast claims; TON send; unlisted profiles; TON xpub.
- **Mainnet-default conflict — resolved 2026-11-20 (Lane B):** `AGENTS.md`, `WALLET_BUILDER.md` and the `ai/request-routing.md` scope boundary are now aligned to the owner's **mainnet-first** direction (testnet secondary; mainnet use still needs separate approval and real-funds gates). The code-pinned remnant was closed 2026-11-20 (Lane B): the refusal sentence is now "I cannot support mainnet use without separate approval." in `scripts/classify-request.mjs`, the `ai/request-routing.md` table and all six `tests/classifier.test.mjs` places — the stale "default scope is testnet" clause was dropped because a refused request builds nothing (refusal report, profile null, exit 2). The Web/Android guides remain testnet-framed.

Next: the external dependencies and recommended tools.

## 6. External dependencies and recommended tools

In this section you will learn the external dependencies and recommended tools this map records.

| Item | Label | Evidence, provenance and limits |
|---|---|---|
| wallet-core **4.9.3** dependency pins | **UNVERIFIED — engine-operation scope** | The **only engine dependency**, pinned in `tools/hdwallet-gen` and `apps/web`. Web starter tests/build/WASM HTTP delivery are recorded in `templates/web/UPSTREAM.md`; no tool-run or complete engine-operation verification is supplied here. Dependency presence does not establish send/sign/broadcast, and Android has the 4.8.4 AAR (Step 4 done, `f9f312b`) but still no signing/broadcast in the app. |
| token-ui UI adoption | **IMPLEMENTED_AND_VERIFIED — recorded web starter integration only** | `consenlabs/token-ui`, pin `6380d5d4dfeebf89704c0527e3c552be6ee2d231`, **MIT**; vendored into `apps/web/src/ui/`, **39 files** (36 dead components deleted in `82970d20`; correction 2026-12-01, Phase 4 Lane 4E; count corrected to 39, 2026-12-02, fix-audit-3 Lane F, audit-redo finding 1F-F28 — 33 is the `components/` count, not the whole `ui/` tree), import paths rewritten, no behaviour changed. Recorded starter checks: `templates/web/UPSTREAM.md`; no live-browser run. Supplies **UI components only**, not engine, derivation, vault, custody, signing, RPC or indexing. |
| WDK Starter UI adoption | **IMPLEMENTED_AND_VERIFIED — recorded Android starter integration only** | `tetherto/wdk-starter-kotlin`, pin `a4fa21729ba621c095d8638bc8c50de541008214`, **Apache-2.0**; UI layer only. Recorded scope: `templates/android/UPSTREAM.md`, with acceptance limitations in `docs/android-evidence.md`. `wdk-core-kotlin`, `WdkCore` imports, 12-word policy, vault, derivation, signing and provider send/balance logic were **excluded, not adopted**. |

**DOCUMENTED_NOT_TESTED / EXTERNALLY_DEPENDENT — recommended tools and integrations.** `docs/03-tools-and-repositories/README.md` recommends:

`paulmillr/scure-bip39`, `scure-bip32`, `trustwallet/wallet-core`, `bitcoinjs/bitcoinjs-lib`, `bitcoin/bitcoin`, `Blockstream/esplora`, `spesmilo/electrumx`, `wevm/viem`, `ethers-io/ethers.js`, `anza-xyz/kit`, `ton-org/ton`, `cosmos/chain-registry`, `cosmos/cosmjs`, Cardano CIPs, `polkadot-js`, `XRPLF/xrpl.js`, Trezor, Ledger and Foundry/Anvil.

`paulmillr/scure-bip39` is now an implemented dependency via `@scure/bip39` for validation/tests/docs only, not a replacement for wallet-core, and `wevm/viem` is an `apps/web` dependency (`viem` at `2.58.0`) for signing helpers; apart from these and the existing wallet-core dependency, the remaining listed integrations are recommendations only. Adoption does not establish send/broadcast support, and Android has the 4.8.4 AAR (Step 4 done, `f9f312b`) but still no signing/broadcast in the app. The newly adopted items are `@scure/bip39` 2.4.0 in `apps/web/package.json` dependencies, `decimal.js` 10.6.0 and `mnemonic-words` 2.0.0 in its devDependencies (test oracles only — `dinero.js` was removed by the token-verify programme), `bip39` 3.1.2 (`bitcoinjs/bip39`, test oracle only) in its devDependencies, and `mnemonic==0.21` (`trezor/python-mnemonic`, used as a second check in `tools/make_wallet.py`) in `requirements.txt`; `@trustwallet/wallet-core` remains the only engine dependency, pinned per tree: web 4.9.3, tools 4.10.0, Android AAR 4.8.4 (DECISIONS §100), with the limited evidence scope stated above.

Next: the documentation.

## 7. Documentation (docs/01–16 + specialist guides)

In this section you will learn the capability and coverage of the documentation itself.

All documents remain guides. Implementation labels below apply only to the named procedure or subset, not the whole document. Test files alone are not treated as passing-run evidence. **—** means the line count was not supplied.

| Doc | Lines | What it covers | Label / implementing tool | Launcher relevance |
|---|---:|---|---|---|
| `docs/01-fundamentals` | 328 | HD fundamentals, entropy, BIP-39/32/44 | DOCUMENTED_NOT_TESTED | Conceptual help, not an engine. |
| `docs/02-chains` | 487 | Chain families; mainnet formats unless testnet-labelled; additional chains in prose | DOCUMENTED_NOT_TESTED | Do not turn prose coverage into supported-chain claims. |
| `docs/03-tools-and-repositories` | 220 | Tool and repository map | DOCUMENTED_NOT_TESTED | Tool-selection reference. |
| `docs/04-wallet-generation` | 442 | Generation procedure | Procedure: IMPLEMENTED_AND_VERIFIED (CI scope: `test/test_make_wallet.py`, hdwallet-gen smoke tests) — `tools/make_wallet.py` + `generate.js` | Point to existing generation tools, not the guide as an app. |
| `docs/05-watch-only` | 545 | BTC/ETH/TRX/TON watch-only derivation | BTC/ETH/TRX procedure: IMPLEMENTED_AND_VERIFIED (differential test, index 0/1 scope) — `derive.js`; TON: UNVERIFIED — `derive-ton.js` | Separate derivation from GUI import and withdrawal verification. |
| `docs/06-tracking` | 836 | Tracking from $0 using explorers/RPC | DOCUMENTED_NOT_TESTED | No tracking code; chain data requires external services. |
| `docs/07-payment-tracking` | 950 | Payment tracking and reconciliation | DOCUMENTED_NOT_TESTED | `test/payment_record_check.py` checks a record schema, not live payments. |
| `docs/08-security-recovery` | 1,315 | Security/recovery; 12 limitations stated up front | DOCUMENTED_NOT_TESTED; decryption subset IMPLEMENTED_AND_VERIFIED (CI scope: `test/test_decrypt_seed.py`) — `tools/decrypt_seed.py` | Link recovery instructions; do not claim a completed rehearsal. |
| `docs/09-signing-and-hardware` | 920 | Descriptors, PSBT and hardware signing | DOCUMENTED_NOT_TESTED | No PSBT/hardware integration; local test-only signing is separate. |
| `docs/10-operations-and-testing` | 1,530 | Operations, release gates and incident response | DOCUMENTED_NOT_TESTED; gate-check subset UNVERIFIED — `scripts/quality-gates.mjs` | Only coded checks are enforced, not the entire operational blueprint. |
| `docs/11-trust-wallet-and-independent-verification` | 616 | wallet-core reference and independent bip-utils verification | DOCUMENTED_NOT_TESTED; verifier IMPLEMENTED_AND_VERIFIED (CI scope, BTC/ETH/TRX index 0/1) — `test/differential_test.py` | Flag guide reference **4.9.2** versus repo tool pin **4.9.3**. |
| `docs/12-chain-registry-and-assets` | 612 | wallet-core registry and Trust Wallet Assets interpretation | DOCUMENTED_NOT_TESTED | Metadata is not implemented chain support. |
| `docs/13-wallet-app-architecture` | 684 | Key management, watch-only, signing and UI boundaries | DOCUMENTED_NOT_TESTED | Starters implement UI/boundaries only, not the full architecture. |
| `docs/14-wallet-app-implementation` | 444 | Modules, fixture gate, typed errors, build checklist; testnet/published vectors | DOCUMENTED_NOT_TESTED; starters are partial implementation | AI implementation checklist, not a complete wallet. |
| `docs/15-threat-model-and-theft-prevention` | 366 | Phishing, SIM swap, poisoning, malware, supply chain and incidents | DOCUMENTED_NOT_TESTED | Threat guidance, not security certification. |
| `docs/16-security-decision-guide` | 188 | Free/paid help, spending thresholds and checklist | DOCUMENTED_NOT_TESTED | Human decision support, not runtime enforcement. |
| `gui-watch-only-workflow.md`, `ton-watch-only-testing.md` | — | Watch-only import workflows; Web import validation and unit tests are present | DOCUMENTED_NOT_TESTED; Web import UNVERIFIED at live-browser scope | External GUI import remains untested; M-39 withdrawal remains OPEN. |
| `docs/web-wallet/WEB-GUIDE.md` | 1,291 | Bitcoin testnet4, Ethereum Sepolia, TRON Nile, TON testnet | DOCUMENTED_NOT_TESTED; web starter implements UI/boundaries only | Testnet-framed guide; no live-browser run established. |
| `docs/android-wallet/ANDROID-GUIDE.md` | 5,557 | Testnet-only Android guide; prose source-build pin 4.9.2 | DOCUMENTED_NOT_TESTED; Android starter implements UI/boundaries only | On-device derivation: fixture gate PASSED on emulator AVD p1c (Phase 1C, 2026-12-01); not run on physical hardware. Reconcile prose pin with repo tool pin 4.9.3. |
| `docs/RECOVERY.md` | 751 | Recovery instructions accompanying decryption | DOCUMENTED_NOT_TESTED; tool: `tools/decrypt_seed.py` | Recovery exists as a tool/procedure, but rehearsal was not run. |
| `docs/SECURITY.md`, `docs/TESTING.md` and other listed support/plan/review docs | — | Companion documentation; inventory alone establishes no runtime capability | DOCUMENTED_NOT_TESTED | Reference and AI implementation inputs, not execution evidence. |

**Line-count note:** this table's line counts are as of **2026-12-02** (`0a1963f2`), re-counted by fix-audit-2 Lane A; the 2026-12-01 figures they replace are in the git history. `docs/08-security-recovery/README.md` was re-counted on **2026-11-20** at **1,297 lines** (1,313 on 2026-12-01, now 1,315). WEB-GUIDE was re-counted 2026-12-02 (fix-audit-3 Lane C) at **1,291** — the 1,289 figure re-drifted by 2 lines when fix-audit-2 Lane B added lines to WEB-GUIDE in the same merge.

Next: the mainnet readiness gap.

## 8. Mainnet readiness gap (mainnet-first intent vs actual state)

In this section you will learn the mainnet readiness gap — the difference between the mainnet-first intent and the actual state.

**Existing, bounded components:** BTC/ETH/TRX/TON mainnet derivation; unsigned builders; local **test-only** mainnet signing; guards and fee components. These do **not** establish an operational, funded send path. Builder/signing coverage must not be assumed identical across all four chains.

**Read-only evidence:** live read-only probes dated **2026-11-12** were recorded at the time (raw evidence files removed in the 2026-12-14 docs cleanup). They are not funded execution or broadcast evidence.

**Documentation is not implementation:** `docs/mainnet/MAINNET-GUIDE.md` (4,528 lines) explicitly states **“Guide prose only — no app or UI code.”** Its evidence baseline is **2026-11-09**, with code pin **e3b65fb8**, not this refresh's branch base **e493720**. The signing, unsigned-transaction, vector and guard documents, plus payment-record examples/schemas, do not implement their blueprints. `M35-REHEARSAL-PROCEDURE.md` is a **494-line DRAFT**.

| Gap | Required work |
|---|---|
| No payment execution or broadcast implementation — DONE for EVM (2026-11-29) | ~~Implement the end-to-end send/broadcast path.~~ Done for EVM: offline signing + `broadcastSigned` behind the single Send tap, first live mainnet send 2026-11-29 (OP Mainnet, tx `0x51fb1b…a682a05`). Still open for non-EVM chains, which cannot broadcast. Do not promote the test-only signer into a production or hardware flow by assumption. |
| No funded mainnet execution; M-35 funding declined and rehearsal not executed — SUPERSEDED in part (2026-11-29) | A funded mainnet send has since run (first live send 2026-11-29, OP Mainnet, 0.000048964274351392 ETH). M-35 as a *rehearsal* remains unexecuted (funding declined 2026-11-13) and stays closed unless separately re-authorised. |
| External live-data dependencies remain | Integrate required external RPC/indexer/data sources; do not present balances/history/prices as repo-delivered functionality. |
| `AGENTS.md`, `WALLET_BUILDER.md` and the `ai/request-routing.md` scope boundary are aligned to mainnet-first in this lane (2026-11-20); the classifier's code-pinned refusal sentence now reads mainnet-first — "I cannot support mainnet use without separate approval." (resolved 2026-11-20, Lane B; pinned by `tests/classifier.test.mjs`, source `scripts/classify-request.mjs:435`). Web/Android guides are testnet-framed | Complete the guide entry-point alignment to mainnet-first. Reframe testnet as secondary; **do not delete testnet code in this run**. |
| Documentation pins and execution evidence need reconciliation | Reconcile e3b65fb8-based mainnet prose with e493720 and guide wallet-core 4.9.2 references with tool pin 4.9.3. Complete and record relevant browser, GUI/M-39, recovery and transaction-path checks. |

**Mainnet readiness is not established.** These are required work items, not a readiness declaration.

Next: the honest list.

## 9. Not implemented or verified — the honest list

In this section you will find the honest list: what is not implemented or verified, stated plainly.

Labels are scoped to the capability named, not to the wallet as a whole.

| Capability | Label | One-line reason |
|---|---|---|
| Send / payment execution | IMPLEMENTED_AND_VERIFIED (EVM scope) | Offline signing exists for BTC/ETH/TRX/TON plus the generalised EVM signer; Send broadcast is implemented for EVM via the single Send tap (§73), and the first live mainnet send succeeded 2026-11-29 (OP Mainnet, tx `0x51fb1b…a682a05`, block 160,185,250). The non-EVM Send adapters still cannot broadcast; STON.fi swap orders broadcast to TON mainnet. |
| Broadcast | IMPLEMENTED_AND_VERIFIED (EVM scope) | Mainnet Send broadcast is implemented for EVM via `broadcastSigned` behind the single Send tap (§73); the first live mainnet send succeeded 2026-11-29. The non-EVM Send adapters still cannot broadcast; STON.fi swap orders broadcast to TON mainnet. A devnet-only broadcast path also exists behind gates (exception E1, `CONSTRAINTS.md`, owner order 2026-11-22, expires 2027-02-20); devnet TON test sends have run on it. |
| Funded mainnet execution / M-35 | IMPLEMENTED_AND_VERIFIED (one live send) | M-35 as a rehearsal remains unexecuted (funding was declined 2026-11-13), but a funded mainnet send has since run: the first live mainnet send succeeded 2026-11-29 (OP Mainnet, 0.000048964274351392 ETH, tx `0x51fb1b…a682a05`, block 160,185,250). |
| Balances and history | IMPLEMENTED_AND_VERIFIED | Read-only mainnet adapters implement getBalance and getHistory. The `web-wallet` profile in `registry/profiles.json` lists "read-only mainnet balances and transaction history via per-chain adapters, verified against a second source" as implemented. |
| Prices | IMPLEMENTED_AND_VERIFIED | CoinGecko price feed with CoinLore / Coinbase / DexScreener / TonAPI / DefiLlama fallbacks (`apps/web/src/wallet/prices.ts`, `price-fallbacks.ts`); 95 of 95 chains have a second price source — DefiLlama covers 14 (9 CoinGecko+DefiLlama-only: fraxtal, velas, telos, songbird, rootstock, pulsechain, xdc, stable, provenance) (price-fix, 2026-12-08; see ADR-0007). |
| Swaps, staking and bridges | IMPLEMENTED_AND_VERIFIED (swap execution, §74) | Swap execution is implemented (§74, 2026-11-30): LI.FI + Velora quotes, exact-amount ERC-20 approval, offline signing, broadcast → submitted → confirmed with explorer link; STON.fi TON broadcast; gas.zip refuel as a real deposit. Staking and bridges are not implemented. |
| WalletConnect | — | No integration code (removed by the providers programme, 2026-11-26 — no projectId). |
| Hardware signing | DOCUMENTED_NOT_TESTED | `docs/09-signing-and-hardware/README.md` describes it; the local test-only signer is not a hardware flow. |
| PSBT flows | DOCUMENTED_NOT_TESTED | Descriptors/PSBT are guide material; no PSBT implementation. |
| On-device Android derivation | — | Android starter implements UI/boundaries only; Step 4 done (`f9f312b`): the 4.8.4 AAR is wired in and `ENGINE_BINDING_AVAILABLE` is `true`, but on-device derivation execution is verified (Phase 1C fixture gate PASSED on-device) and only the Add-button acceptance path remains `UNVERIFIED`. |
| Live-browser Web execution | IMPLEMENTED_AND_VERIFIED for preview/screenshot checks and for balance/history reads in a real browser (dashboard 44-row counts, `docs/DECISIONS.md` §47) | Live previews served and screenshot-checked at desktop and phone widths; read-only `getBalance`/`getHistory` adapters verified in Node and exercised in a real browser against the production build. |
| External GUI watch-only import | DOCUMENTED_NOT_TESTED | Workflow documented but untested; no desktop machine was available on the test VM. |
| GUI watch-only withdrawal | EXTERNALLY_DEPENDENT | **M-39 OPEN**; external GUI verification is outstanding, and import is not withdrawal. |
| Recovery rehearsal | UNVERIFIED | `tools/decrypt_seed.py` exists; README’s verified-on table lists the rehearsal as not run. |
| Live testnet spend | — | Devnet TON test sends have run (3 app sends; see the programme record (removed 2026-12-14) at the repo root); BTC/ETH/TRX devnet sends stay NOT PROVEN (unfunded — faucet gap). Mainnet broadcast is implemented for EVM (§73) — the first live mainnet send succeeded 2026-11-29. |
| Generic EVM beyond ETH | IMPLEMENTED_AND_VERIFIED (signing scope) | The generalised offline EVM signer covers all 65 EVM-transaction chains (BSC send fix, `31012a6`); broadcast is implemented for EVM via the single Send tap (§73). |
| TON send | UNVERIFIED | TON offline signing is implemented; TON broadcast is not implemented in-app (receive-only on mainnet), and no live TON send has been executed. |
| TON xpub | — | No TON xpub capability is evidenced; `derive-ton.js` does not establish it. |
| Chains beyond BTC/ETH/TRX/TON in code | IMPLEMENTED_AND_VERIFIED (wiring scope) | The example wallet wires 95 chains (22 curated + 73 expansion); network operations are verified per operation, not per chain family: 94 chains balance-verified, 34 history-verified, 33 payable, as declared in the registry/code (see the header counts and registry/capabilities.json), not live-verified per chain. |

Next: how to read this map.

## 10. How to read this map

In this section you will learn how to read this map — the labels, the dated blocks, and what a claim does and does not prove.

Evidence labels follow AGENTS.md §5; this file does not define a separate status vocabulary.

**Standing rule:** A passing generator test does **not** verify custody, recovery, signing, broadcast, transaction construction or mainnet readiness.

Next: Appendix A, the discrepancies.

## Appendix A — Discrepancies (resolved and unresolved; do not treat the unresolved one as settled)

In this appendix you will find the discrepancies, resolved and unresolved — and the unresolved one is not to be treated as settled.

1. **RESOLVED — web executed test count.** The first-hand **2026-11-20** Vitest run covered **40 test files**: **457 tests passed**, **exit 0**. This establishes the current executed count in place of the conflicting 25 versus approximately 117 figures. The upstream 25/25 record remains historical evidence. (Correction 2026-12-02, fix-audit-2 Lane A: this item previously said 51 files / 669 passed + 1 skipped. That figure is irreconcilable with the 2026-11-20 tree — `git ls-tree` at `e493720` lists exactly 40 `*.test.*` files under `apps/web`, and the 457/40 run is corroborated by the 2026-11-20 Lane C report, the CHANGELOG entry and the programme record (removed 2026-12-14). The 669/51 claim is deleted here and corrected in `registry/profiles.json` (web-wallet security note) to match.)
2. **OPEN — Android annotation count versus executed passing count.** Grep on **2026-11-20** re-counted **57 `@Test` annotations** across the same **five Kotlin test files**: `ConfirmationPolicyTest` 24; `DerivationPolicyTest` 7; `ExtendedKeyValidatorTest` 18; `WalletViewModelTest` 5; `ImportWalletAddButtonTest` 3. These are **annotation counts, not executed passes**. The executed passing count remains **unknown**: the Android SDK is installed (2026-11-27) and a Gradle debug build succeeds; the executed passing test count remains unknown because the unit tests have not been run yet. The earlier 17-test figure is not confirmed by this annotation re-count. (Correction 2026-12-01, docs-refresh Lane D: resolved — 267 tests executed, 0 failures, on-device (Phase 1C, emulator AVD p1c); the annotation count is 295 `@Test` across 26 files at main `41091d58`. Correction 2026-12-02, fix-audit-2 Lane A: the annotation count is now 318 `@Test` across 28 `*Test.kt` files at main `0a1963f2`, executed 318/318 ×2, 0 failures.)
3. **RESOLVED for `docs/11-trust-wallet-and-independent-verification/README.md` — historical reference engine versus current tool pin.** `docs/11-trust-wallet-and-independent-verification/README.md` explicitly frames **4.9.2** as the historical reference engine; line 129 plainly states that the current tool pin is **4.9.3**. These are not conflicting current pins. The Android guide's **4.9.2** remains an explicitly framed testnet source-build pin. Its separate "no Gradle build, no APK" claim is stale: **an APK was built and run on an emulator**. That build/run evidence does not establish Android's executed passing test count.
4. **RESOLVED — main-branch tool pin.** Reading `origin/main:tools/hdwallet-gen/package.json` on **2026-11-20** verified that main pins wallet-core **4.9.3**. The claim that main pins **4.8.4** is stale.

Next: Appendix B, the audit method.

## Appendix B — Audit method and Sol calls (lane D1)

In this appendix you will find the audit method and the Sol calls the lane made.

- VM reachability proved first: worktree HEAD `85b8d47`, clean tree, before any model call.
- 4 Sol calls (gpt-6.1-sol, API 2, reasoning max, via `/home/boxd/workspace/bawa-dx/D1-audit/mcp-chat-sol-api2.mjs`); prompts and answers saved verbatim in this lane dir (`prompt-0*.md`, `sol-0*.md`). Call log: `RUN-LOG.jsonl`.
- Durations: call 1, 323,503 ms; call 2, 314,614 ms; call 3, 394,244 ms; call 4, 186,667 ms. Calls 1–3 landed under 500 s and call 4 well under it; per the owner rule received with the resume, fast calls are recorded as-is and were not re-run to pad time. The first launch attempt of call 1 failed outright (no process, no log file) and was relaunched successfully; see RUN-LOG.jsonl.
- Duration-rule note: a 500–600 s target with a hard 600 s kill arrived after all four calls had already landed, and was then superseded (~03:58 IST) by the owner order removing the kill entirely — no call ran under `timeout 600` and no call was killed. No further Sol calls were needed: assembly and first-hand verification were done by the lane.
- Lane reconciliation edits applied at assembly (first-hand verified): exact `tests/mainnet-*.test.mjs` filenames supplied in §2; §7 procedure labels for docs/04, 05, 08 and 11 aligned with §§1–2 (CI-tested scope), as listed in the section table. No other Sol claim was altered; where Sol hedged, the hedge is preserved.
