# AGENTS.md

## Contents

- [1. Purpose and baseline](#1-purpose-and-baseline)
- [2. Read order](#2-read-order)
- [3. The routing table](#3-the-routing-table)
- [4. Fixed policy and hard constraints](#4-fixed-policy-and-hard-constraints)
- [5. Evidence vocabulary](#5-evidence-vocabulary)
- [6. Unsupported requests and reporting rules](#6-unsupported-requests-and-reporting-rules)
- [7. Skill routing (check before starting)](#7-skill-routing-check-before-starting)
- [8. Definition of Done](#8-definition-of-done)
- [Documentation entry points](#documentation-entry-points)

## 1. Purpose and baseline

Bawa (`Pr3eve6ti2o/bawa`, `main` line, tip `5937f5d4` (receive-fit merged 2026-12-07; timeline-regen commit `5937f5d4`)) is the AI Wallet Builder’s wallet-engine and canonical-guide repository: one plain request should produce a real, buildable project. It is not a demonstrated full transaction wallet. (Remote heads verified 2026-12-23 with `git ls-remote`: `main`, `gh-pages`, `templates`, the active docs branch and `dependabot/*`. Older programme branches, including `panel-rebuild/token-gaps`, are no longer on the remote; the saved mobile UI is preserved as tag `save/mobile-2026-11-26` (`f5a5f19`). This file tracks the `main` line the guide is written against.)

**Honesty state:** As of 2026-12-07, offline signing for BTC/ETH/TRX/TON/SOL exists in `apps/web/src/wallet/send.ts` (`signBtcOffline`, `signTrxOffline`, `signTonOffline`, `signSolOffline` + `signSplOffline`), and the generalised EVM signer covers all 65 EVM-transaction chains (corrected 2026-12-11; offline signing covers 69 chains in total — 65 EVM plus BTC, TRX, TON and SOL); unsigned-transaction builders exist in `tools/mainnet-tx/unsigned-tx.mjs`. `broadcastSigned` submits for EVM chains when the user taps Send (single-tap flow, §73 — the two-step "Sign offline" → "Send now" is gone); the non-EVM Send adapters do not broadcast (STON.fi swap orders broadcast to TON mainnet when the unverified paths are enabled). The first two live mainnet attempts on OP Mainnet (2026-11-29) were both refused by the node; the third attempt (2026-11-29 ~21:52 IST) SUCCEEDED — 0.000048964274351392 ETH sent, tx `0x51fb1b71026f6e562698839a7822ec92fd14999afa86f57460fb548afa682a05`, block 160,185,250, receipt status 1 (see `docs/DECISIONS.md` §73 "Live validation" and `docs/SEND-FLOW.md` §11.7). Swap execution is now implemented (§74, 2026-11-30): LI.FI + Velora quotes, exact-amount ERC-20 approval, offline signing, broadcast → submitted → confirmed with explorer link; gas.zip refuel and the Add Token rebuild are live too. Survey follow-through (§75, 2026-11-29) added the Kenning lookalike defence in Send and price alerts V1 (foreground only — no server, no background push). (Devnet TON test sends have run: the devnet issues record — repo root, not `docs/`.) A debug APK was built, installed and launched on an emulator at Step 3; welcome and import screens were verified visually. The current Step 6 debug APK has not been installed or launched. The on-device Add-button acceptance path remains **NOT VERIFIED** (taps were swallowed under TCG emulation). Android Steps 3–6 are done: the Step 3 data layer over the Step 1 JSON export (87 chains, 174 RPCs, 4 testnets, 23 tokens, 381 unit tests (re-counted and re-executed 2026-12-03 on the merged fix-audit-3 tree — 354 app + 27 core across 32 files, testDebugUnitTest 354/354 + testReleaseUnitTest 354/354 + core testDebugUnitTest 27/27 + testReleaseUnitTest 27/27, 0 failures; was 318 at main `0a1963f2`, fix-audit-2 Lane A — 303 app + 15 core; 295 at `41091d58` after the Lane 4C merge; 267 at the audit base + 28 new Lane 4C tests)); Step 4 Trust Wallet Core 4.8.4 AAR built from source, commit `f9f312b`, 2026-11-28 — `apps/android/core/libs/wallet-core-4.8.4.aar`, `ENGINE_BINDING_AVAILABLE` is `true`, on-device derivation is bound, not stubbed (see `apps/android/TWC-AAR.md`); Steps 5–6 live balances, prices and history over keyless sources, on-device derivation behind the fixture gate, Receive QR + scanner. The on-device fixture gate has run on-device on emulator AVD `p1c` and PASSED (Phase 1C, 2026-12-01; ETH index-0 from the repo test xpub = published fixture `0xA3Dcd899C0f3832DFDFed9479a9d828c6A4EB2A7`); it has not run on physical hardware. Recovery rehearsal has never been executed. Deep Audit 4 (merged 2026-12-07 at `de0b2624`) fixed 11 new findings, including the A-F13 transaction-list repeat calls (42 → 18 calls) and the E-F4 hero/watch divergence (unified, max divergence ≤ $1.28 on ~$20,950); the Receive-fit rebuild (merged 2026-12-07 at `5937f5d4`) rebuilt Receive so Share fits at 1.00 viewports at 1280, 390 and 412 px widths. Existing helpers do not establish end-to-end transaction capability. Never describe documentation as implemented or untested features as working. Never mark mainnet/production readiness **PASS**.

**Android merge (2026-12-24):** `apps/android` is no longer the watch-only starter described above — it is the full Bawa Android wallet (native Kotlin/Compose, `com.bawa.wallet`, Bawa wallet, 0.11.0/code66, create/import, vault, send, swap, history, prices, NFTs, approvals, watch-only; 31 EVM built-ins + custom networks + non-EVM set, 3,858 unit `@Test`, 1,358 androidTest `@Test`, SDK 36). Starter-era Android claims in this file (watch-only, 381 tests, `:core` module, bundled registry copy) are history. Limits stand: ZEC receive-only, BTC broadcast unproven, no funded mainnet proof claimed for the merge, androidTest needs a device/emulator. Canonical skill: `.agents/skills/perfect-android-wallet/SKILL.md`; state: `apps/android/README.md`. The `android-wallet` generation profile and registry records still describe the starter-era profile and are OPEN for reconciliation — do not quote them as the app's current capability.

The honesty state is the file's most important paragraph, and it is also the one that goes stale fastest. When you land work that changes what the wallet can do, update this paragraph in the same change: name the commit, name the evidence, and keep the older figures as history, not as the current claim. A reader who trusts a stale honesty state will trust a claim the tree no longer supports.

## 2. Read order

Read in this order, and do not skip ahead: each document assumes the ones before it.

1. `AGENTS.md` (this file).
2. `CONSTRAINTS.md` — the written quality bar. Read it before writing code. **Do not weaken it to make a change pass.**
3. `WALLET_BUILDER.md`.
4. `README.md`, then only the request-relevant documents below; use `docs/README.md` as the documentation map.

Before starting a phase of work, check for an applicable skill in §7 below. A lane prompt that names no skill must say why none applies. Review rules, severity taxonomy, and report templates live in `docs/review-rules.md`.

Follow: **parse → plan → profile → engine → chains → template → inspect → scaffold → implement → verify → audit claims → report**. The order matters: routing comes before building, inspection comes before scaffolding, and auditing a claim comes before reporting it. A step skipped silently is a step that will be discovered later, usually by a failing gate.

**Routing precedence:** Follow the mainnet-first direction (ADR-0003): mainnet is the **PRIMARY** target; testnet is secondary/testing. Do not delete testnet code or restrictions.

## 3. The Routing Table

Resolve validated profiles and supported capability/engine/UI choices through `registry/profiles.json`, `registry/capabilities.json`, `registry/engines.json`, `registry/ui.json` and `registry/schemas/`. For profile requests, read `ai/profiles/<profile>.md` and the matching `ai/prompts/create-*.md`. Check expected outcomes against `docs/sample-requests.md`.

**Shared builder:** `node scripts/build-wallet.mjs "<request>"` classifies, generates into `generated/<profile-id>`, verifies and writes a JSON report. Alternatively, use `node scripts/generate-project.mjs <profile-id>` for explicit-profile generation.

Inspect executable code, dependencies and interfaces before use; do not infer arguments from filenames. Run watch-only derivation tools from `tools/hdwallet-gen`, using public roots only.

For Web/Android UI selection, consult `docs/UI-TEMPLATE-REGISTRY.yaml` and `docs/UI-UX-CATALOGUE.md`.

How to read a row: **Request** is what the user asked for, in plain words. **Profile** is the validated profile the request routes to, or the reason it has none. **Read first** names the exact documents to open before doing anything else — open them, do not guess at their contents. **Existing scripts/tools** names the code that already exists for this request. **Status/limits** says what is actually true about that profile: what is verified, what is not, and where the boundary is. A row whose status says `DOCUMENTED_NOT_TESTED` is a guide, not a product; a row whose status says `STARTER_IMPLEMENTED_AND_VERIFIED` is a starter, not a complete wallet.

| Request | Profile | Read first (exact doc paths) | Existing scripts/tools | Status/limits |
| --- | --- | --- | --- | --- |
| Create an HD wallet | `hd-wallet-cli` | `ai/prompts/create-hd-wallet.md`; `docs/01-fundamentals/README.md`; `docs/SECURITY.md` | Shared builder; `python3 tools/make_wallet.py`; `python3 tools/decrypt_seed.py` | Validated profile. Interactive generator uses Trust Wallet Core 4.11.1 WASM; this is not evidence of transaction functionality. |
| Build the Android watch-only starter (no on-device wallet creation) | `android-wallet` | `ai/prompts/create-android-wallet.md`; `docs/android-wallet/ANDROID-GUIDE.md`; `templates/android/UPSTREAM.md` | Explicit-profile generation (`node scripts/generate-project.mjs android-wallet`), not the one-prompt builder; `apps/android` | On-device wallet creation is NOT available: no vault design, no screen wires `CoreWalletEngine.createWallet` — create wallets with the repo tools (`tools/make_wallet.py`, `tools/hdwallet-gen/generate.js`) and import only the extended public key. The one-prompt planner therefore rejects Android `create` requests (`create: NOT_SUPPORTED` in `registry/profiles.json`). Watch-only UI starter plus Steps 3–6: the Step 3 data layer (87 chains, 174 RPCs, 4 testnets, 22 tokens), Step 4 Trust Wallet Core 4.8.4 AAR (commit `f9f312b`, 2026-11-28 — AAR in-tree, `ENGINE_BINDING_AVAILABLE` is `true`, on-device derivation bound; see `apps/android/TWC-AAR.md`), Steps 5–6 live balances, prices and history over keyless sources, on-device derivation behind the fixture gate, Receive QR + scanner. 381 unit tests, all passing (354 app + 27 core across 32 files; re-counted and re-executed 2026-12-03 on the merged fix-audit-3 tree — testDebugUnitTest 354/354 + testReleaseUnitTest 354/354 + core testDebugUnitTest 27/27 + testReleaseUnitTest 27/27, 0 failures; was 318 at main `0a1963f2`, fix-audit-2 Lane A — 303 app + 15 core; 295 at `41091d58` after the Lane 4C merge; 267 at the audit base + 28 new Lane 4C tests). Debug APK built at Step 6; emulator launch was verified at Step 3 and has not been re-run for the Step 6 APK. On-device Add-button acceptance **NOT VERIFIED**; the fixture gate has run on-device on emulator AVD `p1c` and PASSED (Phase 1C, 2026-12-01); it has not run on physical hardware. “professional” is a target, not a readiness claim. |
| Create a Bitcoin watch-only wallet | `watch-only-wallet` | `ai/prompts/create-watch-only-wallet.md`; `docs/01-fundamentals/README.md`; `docs/TESTING.md` | Shared builder; `tools/hdwallet-gen/derive.js`; `tools/hdwallet-gen/derive-daemon.js`; `tools/hdwallet-gen/compare.js` | Validated profile, scoped to BTC for this request. Public roots only; no secret inputs or signing. |
| Create a Bitcoin wallet | `bitcoin-wallet` | `ai/prompts/create-bitcoin-wallet.md`; `docs/01-fundamentals/README.md`; `docs/SECURITY.md` | Shared builder | Validated profile; BTC scaffolding does not establish spending or broadcast capability. |
| Create a Web wallet | `web-wallet` | `ai/prompts/create-web-wallet.md`; `docs/web-wallet/WEB-GUIDE.md`; `templates/web/UPSTREAM.md` | Shared builder; `apps/web` | Starter with in-browser wallet generation/recovery (`create-wallet` and `mnemonic-backup` screens), offline signing for 69 chains (65 EVM-transaction chains plus BTC, TRX, TON and SOL; corrected 2026-12-11, was "BTC/ETH/TRX/TON/SOL + 60 EVM") (Send broadcast implemented for EVM via `broadcastSigned`; non-EVM Send adapters cannot broadcast, STON.fi swap orders broadcast to TON mainnet), swap execution (§74: LI.FI + Velora quotes, exact-amount approval, offline signing, broadcast and confirmation), and read-only balances/history via `apps/web/src/wallet/adapters/`. Vitest on 2026-12-07: 187 test files — 4,822 passed + 5 skipped at main `5937f5d4` (receive-fit merge, gates 14/14 PASS; test-file count re-counted first-hand in this lane: 187 `*.test.*` files under `apps/web/src`; was 184 test files — 4,722 passed + 5 skipped at main `1f8bcb64`, 2026-12-05, docs-refresh-3, registry regeneration + G-02 pre-send simulation, recorded in `docs/index.md` and `docs/CREATE-THIS-SPEC.md` §0; was 178 test files — 4,613 passed + 5 skipped at main `a3a9a246`, 2026-12-04, follow-ups, re-run first-hand on mild-elm, Node v22.23.4, 88.60 s; was 172 test files — 4,463 passed + 5 skipped at main `d436dfe3`, fix-remainders merge, CI web job run 47204035334 attempt 2; was 171 test files — 4,393 passed + 5 skipped at the merged fix-audit-3 tip `9a8c5477`, 2026-12-03, final re-pin pass, first-hand on mild-elm, Node v22.23.4, 90.43 s; was 163 test files — 4,151 passed + 5 skipped at main `4f9b33d9`, 2026-12-02, third deep audit, REDO 2; was 4,141 passed + 5 skipped at `0a1963f2`, 101.81 s, first-hand, fix-audit-2 Lane A on mild-elm, Node v22.23.4; was 137 files — 3,728 passed + 5 skipped at token-gaps `2675504a`, 2026-11-30, with 32 sandbox timeout failures proven environment artefacts by reference comparison against pristine `9ff381eb` — see DECISIONS §74). Full-suite runs in this sandbox are timeout-prone: the same code passes on a full VM, and an external audit run on a 1-CPU sandbox (Node 22.23.5) passed all 130 files, 3,599 passed + 5 skipped in 564 s — so sandbox results vary with machine load, not just CPU count. Treat a clean pass on a quieter/full VM as the reference, and a sandbox timeout cluster as an environment artefact until a reference comparison proves otherwise (earlier figure history: the agents-table history record (removed 2026-12-14)). A price feed exists (CoinGecko, see ADR-0007, docs/adr/0007-price-feed-provider.md, and apps/web/src/wallet/prices.ts). The send preview estimates gas via `eth_estimateGas` (W-02, DECISIONS §77); the price feed is not a fee estimate. The first live mainnet send succeeded 2026-11-29 (OP Mainnet, tx `0x51fb1b71026f6e562698839a7822ec92fd14999afa86f57460fb548afa682a05`, block 160,185,250 — see `docs/DECISIONS.md` §73 "Live validation"); the first two attempts were node-refused (see `docs/SEND-FLOW.md` §11.7). |
| Create a multi-chain (BTC/ETH/TRX/TON) wallet | `multichain-wallet` | `ai/prompts/create-multichain-wallet.md`; `docs/01-fundamentals/README.md`; `docs/TESTING.md` | Shared builder | Validated profile; scaffolding does not prove end-to-end operation on all four chains. |
| Create an EVM wallet | `evm-wallet` | `ai/prompts/create-evm-wallet.md`; `docs/01-fundamentals/README.md`; `docs/SECURITY.md` | Shared builder | Validated profile; EVM scaffolding is not verified transaction functionality. |
| Create a payment tracker | None — AI-guided implementation | `docs/06-tracking/README.md`; `docs/07-payment-tracking/README.md`; `docs/08-security-recovery/README.md`; `docs/RECOVERY.md` | No implemented tracker product; read-only transaction history display exists in `apps/web` via adapters | **DOCUMENTED_NOT_TESTED**. Implement from the guides; do not present documentation or a wallet scaffold as a working tracker. |
| Create a wallet recovery utility | None — AI-guided implementation | `docs/06-tracking/README.md`; `docs/07-payment-tracking/README.md`; `docs/08-security-recovery/README.md`; `docs/RECOVERY.md`; `docs/SECURITY.md` | `python3 tools/decrypt_seed.py` — decryption check only; default `secrets/seed.enc.json`. In-browser recovery also exists in `apps/web` (import/mnemonic-backup screens). | **DOCUMENTED_NOT_TESTED** for the recovery utility. No recovery tool beyond the decryption check; recovery rehearsal **NOT-RUN**. |
| Verify derivation / run the differential test | Selected profile | `docs/TESTING.md`; `docs/mainnet/MAINNET-VECTORS.md` | `python3 test/differential_test.py`; `tools/hdwallet-gen/compare.js` | Independent differential coverage is BTC/ETH/TRX index 0 and 1, BTC change 0, and TON (`test/differential_test.py:10,44-46,119-135`). Report actual execution results. |
| Mainnet fee check / unsigned transaction / local signing | Helper request; no separate validated profile | `docs/SECURITY-RELEASE-GATES.md`; `docs/mainnet/MAINNET-GUIDE.md`; `docs/mainnet/MAINNET-GUARDS.md`; `docs/mainnet/MAINNET-UNSIGNED-TX.md`; `docs/mainnet/MAINNET-SIGNING.md`; `docs/mainnet/MAINNET-VECTORS.md`; `docs/mainnet/M35-REHEARSAL-PROCEDURE.md` | `tools/mainnet-fees/fees.mjs`; `tools/mainnet-guards/mainnet-guards.mjs`; `tools/mainnet-tx/unsigned-tx.mjs`; `tools/mainnet-signing/local-signing.mjs` | Helpers exist; inspect before use. Signing is local-only and never broadcasts. Verification must not sign or broadcast; real-funds gates and required approvals still apply. |

Profiles: 12
Chains: 95 (22 curated by default + 73 expansion — see registry/capabilities.json; corrected 2026-12-11, was 87)

ADR reference: ADR-0007 (docs/adr/0007-price-feed-provider.md)
ADR reference: ADR-0008 (docs/adr/0008-ecdsa-residual-risk.md)

## 4. Fixed policy and hard constraints

Vault locking and key storage are governed by the following fixed policy. This section is not guidance — it is the set of settings and boundaries that no change may silently alter. If your change touches any of them, say so in the report and get the owner's explicit approval first.

The vault key lives in memory only while the vault is open. No key is ever stored: `autoUnlock()` and the stored-key helpers were DELETED (password-only, owner order 2026-11-28, DECISIONS §54), and any `bawa-vault-key` left by an older build is deleted on every boot by `removeLegacyStoredKey()`. A locked boot does not rehydrate persisted addresses. Auto-lock is an optional setting on the /security page, off by default — toggle plus duration (Immediately / 1 minute / 5 minutes / 15 minutes / 1 hour / 1 day); when enabled, the vault locks after the chosen period and unlocking needs the password. Password is optional at create/import (≥8 chars only when entered); no-password vaults derive the envelope key from the empty password. See `apps/web/src/wallet/auto-lock.ts` and `apps/web/src/wallet/vault.ts`, and `docs/CREATE-THIS-SPEC.md` §4.

Never silently change these settings or boundaries:

- **Derivation:** BTC `m/84'/0'/0'/0/i`; ETH `m/44'/60'/0'/0/i`; TRX `m/44'/195'/0'/0/i`; TON `m/44'/607'/0'`. A changed path derives different addresses from the same words — a wallet that restores to empty.
- **Seed and vault:** BIP-39, 24 words, empty passphrase; AAD `nova-shop-seed-v1`. Permissions: `secrets/` **0700**, `seed.enc.json` **0600**, `.env` **0600**.
- **Adapter boundary:** Chain adapters NEVER receive mnemonics, seeds, private keys, xprvs or vault keys, including in tests. An adapter that receives a secret can send it to a network endpoint; the boundary is what makes that impossible by construction.
- **UI boundary:** UI is presentation only — never derivation, storage or signing policy.
- **Test keys:** fresh, real, functional test seed phrases / private keys MAY be generated for testing only (user-approved 2026-11-10). They are test-only: never production or existing keys, never funded with real mainnet funds. Placeholders are not required.
- **Secrets:** Never use real user mnemonics or private keys as test fixtures. Redact secrets everywhere, including prompts, logs and reports.
- **Network direction:** Mainnet is the **PRIMARY** target; testnet is secondary/testing. Do not delete testnet code or restrictions. Mainnet work remains subject to real-funds gates and separate approval wherever required.
- **Model policy:** hands-on Muse only for this repository's work (SUPERSEDED (owner, 2026-12-01): the earlier external-model routing rule no longer applies; external review is text-only and only when the owner authorises it for a named task).
- **Transaction safety:** Never sign or broadcast during verification on any network. Any future transaction functionality requires a documented preflight/dry-run. Send broadcast is enabled for EVM chains only, behind the user's explicit Send tap (§73); swap execution also broadcasts signed STON.fi orders to TON mainnet, and the non-EVM Send adapters do not broadcast; nothing auto-sends, and no new broadcast path may be built or enabled without the owner's explicit approval.

## 5. Evidence vocabulary

Use exactly these labels, with exactly these meanings. A label is a claim about evidence, not a synonym for "done". If you are unsure which label applies, the answer is the weaker one — a claim overstated is worse than a claim understated, because it invites someone to rely on verification that never happened.

- **IMPLEMENTED_AND_VERIFIED** — Implemented behaviour supported by scoped, performed verification.
- **STARTER_IMPLEMENTED_AND_VERIFIED** — Verified starter behaviour only; not a complete transaction wallet.
- **DOCUMENTED_NOT_TESTED** — Documented design or procedure without execution evidence.
- **PROPOSED** — Suggested work or a plan, not implementation.
- **OPEN** — Unresolved decision, issue or gate.
- **EXTERNALLY_DEPENDENT** — Progress requires an external prerequisite.
- **UNVERIFIED** — Code or a claim without sufficient verification evidence.

The distinction that matters most in practice is between `IMPLEMENTED_AND_VERIFIED` and `DOCUMENTED_NOT_TESTED`: the first says "this was built and this check ran"; the second says "this is written down and nothing has run". A starter that is `STARTER_IMPLEMENTED_AND_VERIFIED` is verified only within its starter scope — the label itself carries the limit, and dropping the `STARTER_` prefix would be a false claim.

## 6. Unsupported requests and reporting rules

If no validated profile or available capability covers the request, state the gap, ask only necessary clarifications and propose AI-guided implementation through the relevant guides. Do not invent profile IDs, tools, interfaces or evidence, or silently substitute a starter for the requested feature.

Every report must include:

- Selected profile and actual scope.
- Changed files and observed generated output/report locations.
- What works, what is mocked, what failed or was not run.
- Unresolved items, external dependencies and the next gate.
- An evidence table:

| Item / scope | Evidence label | Check | Evidence or reason not run | Mocks / limits | Next gate |
| --- | --- | --- | --- | --- | --- |
| … | … | PASS / FAIL / NOT-RUN | … | … | … |

Use **PASS** only for a performed check with supporting evidence, **FAIL** for a performed check that failed, and **NOT-RUN** for anything not performed, including blocked checks. **NOT-RUN is never a pass.** Test counts and file presence are not proof that tests passed. Audit every capability claim against its evidence and scope before reporting.

The reporting rules exist because a report is what the owner acts on. A report that calls a blocked check a pass sends the owner into work that cannot be verified; a report that omits what was mocked invites the owner to believe a demo is a product. The evidence table is the mechanism that prevents both: every row names what was checked, what the evidence is, and what the next gate is.

## 7. Skill routing (check before starting)

Before starting a phase of work, check this table and read the skill it names. A lane prompt that names no skill must say why none applies — "no skill" is a finding, not a default.

| Phase | Check first |
| --- | --- |
| Any code change | `code-review-and-quality` (five axes); `test-driven-development` (failing test first) |
| Setting or changing the quality bar | `constraint-driven-development` (`CONSTRAINTS.md`); never weaken it to pass |
| CI / gates / releases | `ci-cd-and-automation`; `shipping-and-launch` (release procedure) |
| Browser-facing change | `browser-testing-with-devtools` (verify in a real browser); `webapp-testing` (harness shape) |
| A failure you cannot explain | `debugging-and-error-recovery` (triage checklist, root cause, guard) |
| Adding logging, metrics, retries | `observability-and-instrumentation` (questions first, sanitised fields only) |
| Docs or a decision | `documentation-and-adrs` (ADR for reversible-expensive decisions); `docs-governance` principles (one home per fact) |
| Simplification | `simplify-codebase` (survey mode first: coverage map, proof record, no deletions without proof) |
| Planning / splitting work | `planning-and-task-breakdown` (`tasks/plan.md`, `tasks/todo.md`) |
| Commits, branches, releases | `git-workflow-and-versioning` (worktrees for parallel agents; `tasks/` discipline) |

## 8. Definition of Done

A change is done when all of these hold:

- The checks in `CONSTRAINTS.md` pass on its files (types, lint,
 tests, build, audit, bundle-size gate, E2E where applicable).
- No test was skipped or deleted without a reason in the commit
 message; no suppression comment was added; no threshold was moved.
- Every code change lists its affected docs (`docs:affected`), and
 those docs are current (drift check green).
- The report states what was verified (with counts and commands),
 what was not run, and what remains open. A green suite on an
 unreviewed scope is not done.
- No broadcast was performed during verification on any network; no real crypto was moved; no NEW broadcast path was built or enabled (mainnet broadcast for EVM exists behind the user's explicit Send tap — Send-fix merge `9d0344b`, single-tap flow §73; nothing auto-sends, signing stays offline);
 (Exception E1, CONSTRAINTS.md, owner 2026-11-22, expires 2027-02-20: a devnet-only broadcast path exists behind gates. See docs/CREATE-THIS-SPEC.md §0.1 and §10.)
 no fake data was introduced; no secret entered source, logs, or
 fixtures.
- The change is on a local-only branch until verified and the owner
 gives the go-ahead (fix-review rule). Nothing is pushed on the
 strength of this file alone.

The last bullet is the one most often misunderstood: a green suite proves the checks that ran, not the change. The owner gives the go-ahead when the report shows what was verified, what was not run, and what remains open — and only then does the change move. A change pushed on the strength of this file alone has skipped the only gate that cannot be automated.

## Documentation entry points

- Agent-readable map: `apps/web/public/llms.txt` (+ `llms-full.txt`) — generated by `scripts/generate-llms-txt.mjs`, never hand-edited; CI checks it is fresh.
- Human map: `docs/index.md` (Diátaxis quadrants: tutorials, how-to, reference, explanation).
- Documentation system (how docs are organised, written and checked): `docs/DOCUMENTATION.md`. Style: `docs/STYLE-GUIDE.md`. Templates: `docs/templates/`.
- Canonical spec: `docs/CREATE-THIS-SPEC.md` (§0–§33). Decisions: `docs/DECISIONS.md`.
- To build: `docs/BUILD-WITH-PROMPTS.md` — the ordered copy-paste prompt sequence for the web and Android wallets, the Android first decisions, and the complete republish procedure. Every entry document routes building there; if one does not, it is stale.

When you are unsure where a fact lives, start from the human map (`docs/index.md`) for reading and the agent map (`llms.txt`) for machine consumption. Both are generated or maintained from the same inventory; a fact that appears in neither is a fact without a home, and the fix is to give it one — see `docs/inventory.md`.
