# Sample requests

Run these commands from the repository root. The workflow classifies the request, generates a differentiated project for its profile into `generated/<profile-id>`, verifies that generated project, and writes the results to a JSON report. `VERIFIED` describes a successful step, not a fully featured wallet.

Web uses npm. Android uses the Gradle wrapper, with `JAVA_HOME` pointing to
JDK 17 and `ANDROID_HOME` pointing to an Android SDK with platform 35 installed.
Successful outcomes assume the required toolchains and dependencies are available.

## 1. Create a Web wallet

~~~sh
node scripts/build-wallet.mjs "Create a Web wallet" --out reports/web-report.json
~~~

- Expected profile: `web-wallet`.
- Expected platforms: `[web]`.
- Expected outcome: generate, setup, build and test are each `VERIFIED`.
- Capability boundary: Web derives in-browser via wallet-core WASM, as documented. Balances and history are now implemented via read-only mainnet adapters, and send is now implemented as offline signing with a local-sign builder for 64 chains: the generalised EVM signer covers all 60 EVM-transaction chains (`signEvmOffline`, `send.ts:1788`, generalised via `evmChainId` at `:1823-1831`), plus BTC, TRX, TON and SOL (native SOL and SPL tokens) — `signBtcOffline` `send.ts:2277`, `signTrxOffline` `send.ts:2676`, `signTonOffline` `send.ts:2951`, `signSolOffline` `send.ts:4962`, `signSplOffline` `send.ts:5197` — (line numbers re-pinned at the Lane G merge, verified first-hand in `apps/web/src/wallet/send.ts`; were `:1795` / `:1829-1837` / `:2236` / `:2625` / `:2900` / `:4889` / `:5124` at the fix-audit-3 merge; were `:1712` / `:1736-1744` / `:2145` / `:2406` / `:2658` / `:4506` / `:4741` at main `4f9b33d9`, fix-audit-3 Lane F, audit-redo finding 1F-F25) with ERC-20, TRC-20 and Jetton token transfers. The capability record verifies local-sign for the four adapter chains only (BTC, ETH, TRX, TON); the other builders are implemented but not verified to the record's bar, so do not claim the record verifies them. EVM broadcast is enabled via the single Send tap (first live mainnet send 2026-11-29; other chains still cannot broadcast), and prices are implemented via a CoinGecko feed covering all 87 chains, with per-chain fresh/expired/unavailable/error states and portfolio totals that include only fresh-quoted balances. Verification does not remove these limitations.

## 2. Create an Android wallet — NOT a one-prompt request

There is no one-prompt Android create. The Android starter is watch-only
and cannot create a wallet on-device (no vault design; no screen wires
`CoreWalletEngine.createWallet`), so the one-prompt workflow rejects the
request at the planner:

~~~sh
node scripts/build-wallet.mjs "Create an Android wallet" --out reports/android-report.json
~~~

- Expected outcome: `PLAN REJECTED`, exit 2, nothing generated. The report
  carries `planRejection` with `OPERATION_NOT_SUPPORTED` (`create` is
  `NOT_SUPPORTED` for `android-wallet` in `registry/profiles.json`).
- Expected profile: `android-wallet` (classification succeeds; the planner
  rejects it).

Scaffold the Android starter explicitly instead:

~~~sh
node scripts/generate-project.mjs android-wallet
~~~

- Expected outcome: the starter is copied into `generated/android-wallet`
  (187 files), with a README stating what is implemented and what is missing.
- Verify the generated starter (or `apps/android` directly) with the Android
  toolchain (`JAVA_HOME` JDK 17, `ANDROID_HOME` SDK with platform 35):
  `./gradlew assembleDebug` and `./gradlew testDebugUnitTest`. If either
  variable is missing, setup is `SKIPPED`, not `FAILED` or `VERIFIED`; this
  must not be presented as a verified Android build or test.
- Capability boundary: on-device derivation is bound via the source-built Trust Wallet Core 4.8.4 AAR (Step 4 DONE, `f9f312b`, 2026-11-28 — `apps/android/core/libs/wallet-core-4.8.4.aar`, `ENGINE_BINDING_AVAILABLE` is `true`); on-device derivation is implemented (Step 6, `f0a85aa`, `CoreAddressDeriver`) for BTC/ETH/TRX, covered by JVM unit tests (381 `@Test` across 32 files — 354 app + 27 core — counted first-hand at the fix-audit-3 merge; was 335 across 30 files, counted 2026-12-02, fix-audit-3 Lane B; was 321 across 28 files at main `4f9b33d9`, 306 app + 15 core; was 295 across 26 files, counted 2026-12-01, docs-refresh Lane D) — the on-device fixture gate has run on-device and PASSED (Phase 1C, emulator AVD p1c). Live balances, prices and transaction history run over keyless public providers (Steps 5–6). Wallet creation and backup are repository-tools only (`tools/make_wallet.py`, `tools/hdwallet-gen/generate.js`); send, sign and broadcast are not implemented.

## 3. Create a multi-chain wallet

~~~sh
node scripts/build-wallet.mjs "Create a multi-chain wallet" --out reports/multichain-report.json
~~~

- Expected profile: `multichain-wallet`.
- Expected platforms: `[cli]`.
- Expected outcome: generate and verify are each `VERIFIED` (the CLI scaffold runs `verify.mjs` in the generated directory).
- The generated project is the CLI scaffold for BTC/ETH/TRX/TON: generation plus BTC/ETH/TRX watch-only derivation via the repository tools. TON is generation-only.
- Capability boundary: BTC/ETH/TRX watch-only derivation via the repository tools, fixtures exact; TON generation-only; no send, balances or broadcast.

## What the workflow does not do

- It does not write new wallet code from scratch; it generates a differentiated project for the profile from the installed starters and templates, and verifies it.
- It does not sign or broadcast transactions.
- It does not invent capabilities or treat mock/unresolved features as implemented.
- A `FAILED` step stops later steps for that platform. Those later steps are
  `NOT-RUN`, never a pass. `SKIPPED` is not a pass either.
