# Sample requests

> **Scope:** this page is the worked examples for the one-prompt wallet-build workflow: three sample requests, the exact command for each, and the expected outcome — profile, platforms, and what `VERIFIED` does and does not mean. Run these commands from the repository root.
>
> **What the workflow does.** The workflow classifies the request, generates a differentiated project for its profile into `generated/<profile-id>`, verifies that generated project, and writes the results to a JSON report. It generates from the installed starters and templates and verifies the result; it does not write new wallet code from scratch.
>
> **What `VERIFIED` means.** `VERIFIED` describes a successful step, not a fully featured wallet. A step is verified when it ran and its checks passed — it does not mean the generated project has every capability, and it does not mean a capability that was never exercised is proven. The capability boundaries in each section below state what the verification actually covers; do not claim more than the boundary says.
>
> **Toolchains.** Web uses npm. Android uses the Gradle wrapper, with `JAVA_HOME` pointing to JDK 17 and `ANDROID_HOME` pointing to an Android SDK with platform 36 installed. Successful outcomes assume the required toolchains and dependencies are available — a missing toolchain is `SKIPPED`, not a pass and not a failure (see [What the workflow does not do](#what-the-workflow-does-not-do)).
>
> **What you will be able to do after reading this page:** run each of the three sample requests, predict the expected profile and outcome before running it, and tell a verified step from a verified capability.

## Contents

- [1. Create a Web wallet](#1-create-a-web-wallet)
- [2. Create an Android wallet](#2-create-an-android-wallet)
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
- Capability boundary: Web derives in-browser via wallet-core WASM, as documented. Balances and history are now implemented via read-only mainnet adapters, and send is now implemented as offline signing with a local-sign builder for 69 chains: the generalised EVM signer covers all 65 EVM-transaction chains (`signEvmOffline`, `send.ts:1788`, generalised via `evmChainId` at `:1823-1831`), plus BTC, TRX, TON and SOL (native SOL and SPL tokens), which are sign-only — `signBtcOffline` `send.ts:2277`, `signTrxOffline` `send.ts:2676`, `signTonOffline` `send.ts:2951`, `signSolOffline` `send.ts:4962`, `signSplOffline` `send.ts:5197` — (line numbers re-pinned at the Lane G merge, verified first-hand in `apps/web/src/wallet/send.ts`; were `:1795` / `:1829-1837` / `:2236` / `:2625` / `:2900` / `:4889` / `:5124` at the fix-audit-3 merge; were `:1712` / `:1736-1744` / `:2145` / `:2406` / `:2658` / `:4506` / `:4741` at main `4f9b33d9`, fix-audit-3 Lane F, audit-redo finding 1F-F25) with ERC-20, TRC-20 and Jetton token transfers. The capability record verifies local-sign for the four adapter chains only (BTC, ETH, TRX, TON); the other builders are implemented but not verified to the record's bar, so do not claim the record verifies them. EVM broadcast is enabled via the single Send tap on the 65 EVM chains (first live mainnet send 2026-11-29; BTC, TRX, TON and SOL remain sign-only and cannot broadcast via Send), and prices are implemented via a multi-source feed covering all 95 chains, with per-chain fresh/expired/unavailable/error states and portfolio totals that include only fresh-quoted balances. Verification does not remove these limitations.

The line-number history in brackets is there because `send.ts` moves: the same function has lived at three different line numbers across three merges. If you open `send.ts` and the function is not at the line this page cites, check the tip — the function is the stable reference, the line number is not.

## 2. Create an Android wallet

The Android wallet is the full Bawa Android wallet (`apps/android`, `com.bawa.wallet`, self-custodial create/import/restore, vault, send, swap, history, prices, NFTs, approvals, watch-only), merged 2026-12-24. The one-prompt workflow accepts Android `create` since that merge; the starter-era planner rejection is retired history.

Listing 2: Creating an Android wallet from one prompt.

```sh
node scripts/build-wallet.mjs "Create an Android wallet" --out reports/android-report.json
```

- Expected outcome: the planner accepts `create` for `android-wallet` and the full Android wallet is generated. Setup, build and test are `VERIFIED` when the toolchain below is present, and `SKIPPED` — not a pass — when it is missing.
- Expected profile: `android-wallet`.

Generate the Android wallet explicitly instead:

Listing 3: Generating the Android wallet directly.

```sh
node scripts/generate-project.mjs android-wallet
```

- Expected outcome: the full wallet is copied into `generated/android-wallet`, with a README stating what is implemented and what is missing.
- Verify the generated wallet (or `apps/android` directly) with the Android toolchain (`JAVA_HOME` JDK 17, `ANDROID_HOME` SDK with platform 36): `./gradlew assembleDebug` and `./gradlew testDebugUnitTest`. If either variable is missing, setup is `SKIPPED`, not `FAILED` or `VERIFIED`; this must not be presented as a verified Android build or test. A skipped setup proves nothing about the build — it proves the toolchain was absent.
- Capability boundary: the full self-custodial wallet — create/import/restore on-device with a vault, send, swap, history, prices, NFTs, approvals and watch-only. Android carries its own chain set (29 EVM built-ins plus custom networks and its non-EVM set; `apps/android/README.md`) and does not bundle the web 95-chain registry export. The Trust Wallet Core 4.8.4 AAR is in `apps/android/app/libs/`. Counts: 377 main Kotlin, 3,863 unit `@Test`, 1,358 androidTest `@Test`, 49 files in `ui/screens/`. Limits: ZEC receive-only, BTC broadcast unproven, no funded mainnet proof claimed for the merge.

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

For the wallet the Web sample generates, see the [web wallet guide](web-wallet/WEB-GUIDE.md). For the Android wallet it generates, see the [Android wallet guide](android-wallet/ANDROID-GUIDE.md). For the reference implementation behind the multi-chain CLI scaffold, see [Implementation](IMPLEMENTATION.md).
