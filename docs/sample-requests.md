# Sample requests

> **Scope:** this page is the worked examples for the one-prompt wallet-build workflow: three sample requests, the exact command for each, and the expected outcome — profile, platforms, and what `VERIFIED` does and does not mean. Run these commands from the repository root.
>
> **What the workflow does.** The workflow classifies the request, generates a differentiated project for its profile into `generated/<profile-id>`, verifies that generated project, and writes the results to a JSON report. It generates from the installed starters and templates and verifies the result; it does not write new wallet code from scratch.
>
> **What `VERIFIED` means.** `VERIFIED` describes a successful step, not a fully featured wallet. A step is verified when it ran and its checks passed — it does not mean the generated project has every capability, and it does not mean a capability that was never exercised is proven. The capability boundaries in each section below state what the verification actually covers; do not claim more than the boundary says.
>
> **Toolchains.** Web uses npm. Android uses the Gradle wrapper, with `JAVA_HOME` pointing to JDK 17 and `ANDROID_HOME` pointing to an Android SDK with platform 35 installed. Successful outcomes assume the required toolchains and dependencies are available — a missing toolchain is `SKIPPED`, not a pass and not a failure (see [What the workflow does not do](#what-the-workflow-does-not-do)).
>
> **What you will be able to do after reading this page:** run each of the three sample requests, predict the expected profile and outcome before running it, and tell a verified step from a verified capability.

## Contents

- [1. Create a Web wallet](#1-create-a-web-wallet)
- [2. Create an Android wallet — NOT a one-prompt request](#2-create-an-android-wallet--not-a-one-prompt-request)
- [3. Create a multi-chain wallet](#3-create-a-multi-chain-wallet)
- [What the workflow does not do](#what-the-workflow-does-not-do)

## 1. Create a Web wallet

Listing 1: Building a Web wallet from one prompt.

```sh
node scripts/build-wallet.mjs "Create a Web wallet" --out reports/web-report.json
```

- Expected profile: `web-wallet`.
- Expected platforms: `[web]`.
- Expected outcome: generate, setup, build and test are each `VERIFIED`.
- Capability boundary: Web derives in-browser via wallet-core WASM, as documented. Balances and history are now implemented via read-only mainnet adapters, and send is now implemented as offline signing with a local-sign builder for 64 chains: the generalised EVM signer covers all 60 EVM-transaction chains (`signEvmOffline`, `send.ts:1788`, generalised via `evmChainId` at `:1823-1831`), plus BTC, TRX, TON and SOL (native SOL and SPL tokens) — `signBtcOffline` `send.ts:2277`, `signTrxOffline` `send.ts:2676`, `signTonOffline` `send.ts:2951`, `signSolOffline` `send.ts:4962`, `signSplOffline` `send.ts:5197` — (line numbers re-pinned at the Lane G merge, verified first-hand in `apps/web/src/wallet/send.ts`; were `:1795` / `:1829-1837` / `:2236` / `:2625` / `:2900` / `:4889` / `:5124` at the fix-audit-3 merge; were `:1712` / `:1736-1744` / `:2145` / `:2406` / `:2658` / `:4506` / `:4741` at main `4f9b33d9`, fix-audit-3 Lane F, audit-redo finding 1F-F25) with ERC-20, TRC-20 and Jetton token transfers. The capability record verifies local-sign for the four adapter chains only (BTC, ETH, TRX, TON); the other builders are implemented but not verified to the record's bar, so do not claim the record verifies them. EVM broadcast is enabled via the single Send tap (first live mainnet send 2026-11-29; other chains still cannot broadcast), and prices are implemented via a CoinGecko feed covering all 87 chains, with per-chain fresh/expired/unavailable/error states and portfolio totals that include only fresh-quoted balances. Verification does not remove these limitations.

The line-number history in brackets is there because `send.ts` moves: the same function has lived at three different line numbers across three merges. If you open `send.ts` and the function is not at the line this page cites, check the tip — the function is the stable reference, the line number is not.

## 2. Create an Android wallet — NOT a one-prompt request

There is no one-prompt Android create. The Android starter is watch-only and cannot create a wallet on-device (no vault design; no screen wires `CoreWalletEngine.createWallet`), so the one-prompt workflow rejects the request at the planner:

Listing 2: The rejected request — run it to see the rejection, not to get a wallet.

```sh
node scripts/build-wallet.mjs "Create an Android wallet" --out reports/android-report.json
```

- Expected outcome: `PLAN REJECTED`, exit 2, nothing generated. The report carries `planRejection` with `OPERATION_NOT_SUPPORTED` (`create` is `NOT_SUPPORTED` for `android-wallet` in `registry/profiles.json`).
- Expected profile: `android-wallet` (classification succeeds; the planner rejects it). The classification working and the planner rejecting are two different things: the workflow understood the request, and then refused it because the profile cannot do what was asked. That is the correct outcome, not a failure of the workflow.

Scaffold the Android starter explicitly instead:

Listing 3: Scaffolding the Android starter directly.

```sh
node scripts/generate-project.mjs android-wallet
```

- Expected outcome: the starter is copied into `generated/android-wallet` (187 files), with a README stating what is implemented and what is missing.
- Verify the generated starter (or `apps/android` directly) with the Android toolchain (`JAVA_HOME` JDK 17, `ANDROID_HOME` SDK with platform 35): `./gradlew assembleDebug` and `./gradlew testDebugUnitTest`. If either variable is missing, setup is `SKIPPED`, not `FAILED` or `VERIFIED`; this must not be presented as a verified Android build or test. A skipped setup proves nothing about the build — it proves the toolchain was absent.
- Capability boundary: on-device derivation is bound via the source-built Trust Wallet Core 4.8.4 AAR (Step 4 DONE, `f9f312b`, 2026-11-28 — `apps/android/core/libs/wallet-core-4.8.4.aar`, `ENGINE_BINDING_AVAILABLE` is `true`); on-device derivation is implemented (Step 6, `f0a85aa`, `CoreAddressDeriver`) for BTC/ETH/TRX, covered by JVM unit tests (381 `@Test` across 32 files — 354 app + 27 core — counted first-hand at the fix-audit-3 merge; was 335 across 30 files, counted 2026-12-02, fix-audit-3 Lane B; was 321 across 28 files at main `4f9b33d9`, 306 app + 15 core; was 295 across 26 files, counted 2026-12-01, docs-refresh Lane D) — the on-device fixture gate has run on-device and PASSED (Phase 1C, emulator AVD p1c). Live balances, prices and transaction history run over keyless public providers (Steps 5–6). Wallet creation and backup are repository-tools only (`tools/make_wallet.py`, `tools/hdwallet-gen/generate.js`); send, sign and broadcast are not implemented.

## 3. Create a multi-chain wallet

Listing 4: Building a multi-chain (CLI) wallet from one prompt.

```sh
node scripts/build-wallet.mjs "Create a multi-chain wallet" --out reports/multichain-report.json
```

- Expected profile: `multichain-wallet`.
- Expected platforms: `[cli]`.
- Expected outcome: generate and verify are each `VERIFIED` (the CLI scaffold runs `verify.mjs` in the generated directory).
- The generated project is the CLI scaffold for BTC/ETH/TRX/TON: generation plus BTC/ETH/TRX watch-only derivation via the repository tools. TON is generation-only.
- Capability boundary: BTC/ETH/TRX watch-only derivation via the repository tools, fixtures exact; TON generation-only; no send, balances or broadcast. "Fixtures exact" means the generated project's derivation matches the published fixtures exactly — that is what `verify.mjs` checks.

## What the workflow does not do

- It does not write new wallet code from scratch; it generates a differentiated project for the profile from the installed starters and templates, and verifies it.
- It does not sign or broadcast transactions.
- It does not invent capabilities or treat mock/unresolved features as implemented.
- A `FAILED` step stops later steps for that platform. Those later steps are `NOT-RUN`, never a pass. `SKIPPED` is not a pass either. The three outcomes are distinct and must not be conflated: `FAILED` means it ran and failed; `NOT-RUN` means it never ran because an earlier step failed; `SKIPPED` means a prerequisite (usually a toolchain) was missing. Only `VERIFIED` is a pass, and only for the step it names.

## Next step

For the wallet the Web sample generates, see the [web wallet guide](web-wallet/WEB-GUIDE.md). For the Android starter it scaffolds, see the [Android wallet guide](android-wallet/ANDROID-GUIDE.md). For the reference implementation behind the multi-chain CLI scaffold, see [Implementation](IMPLEMENTATION.md).
