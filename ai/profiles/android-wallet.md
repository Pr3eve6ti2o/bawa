# android-wallet

- Platform: android
- Status: IMPLEMENTED_AND_VERIFIED — full Bawa Android wallet merged 2026-12-24 (`apps/android`, `com.bawa.wallet`, Bawa wallet, 0.11.0/versionCode 66); limits in Missing below stand.
- Chains: btc, eth, trx, ton (planner core set; the app itself carries 29 EVM built-ins plus custom networks and the non-EVM set in `apps/android/README.md`)
- Engine: trust-wallet-core 4.8.4 — IMPLEMENTED_AND_VERIFIED
- UI: custom-compose / and-04-custom-compose — IMPLEMENTED_AND_VERIFIED
- Verification: IMPLEMENTED_AND_VERIFIED

<!-- Derived from registry/profiles.json. Do not edit by hand; re-generate after any registry change. -->

Operations map (from `registry/profiles.json`): create I&V · derive I&V · restore I&V · receive I&V · balance I&V · history I&V · fee-quote I&V · plan-transfer I&V · local-sign I&V · verify-signature documented-not-tested. The planner therefore accepts Android `create` requests; the starter-era rejection is retired.

## Implemented

- 49-screen custom Compose wallet (HouseKit/Theme tokens) with honest loading/empty/error states
- on-device wallet creation, import and restore with encrypted vault and biometric unlock
- watch-only wallets alongside full-custody wallets from one mnemonic
- receive QR display and QR scanner (CameraX + ML Kit barcode)
- live balances, prices and transaction history via keyless public providers
- send with fee-quote, plan-transfer and local-sign on device; swap via keyless aggregators
- 29 EVM built-ins plus custom networks and the non-EVM set in `apps/android/README.md`
- NFTs, approvals, address book and mini features (on/off, defaults ON)

## Missing

- ZEC send (receive-only)
- proven BTC broadcast
- funded mainnet proof for the 2026-12-24 merge
- androidTest device/emulator run for the merge (1,358 `@Test` NOT-RUN)
- WalletConnect (absent by design; in-app browser https-only, EIP-1193 provider bridge for Discover catalogue DApps only, other pages view-only)
- release signing in-tree (owner-held keystore; unsigned release by design)

## Security boundaries

- mnemonics, seeds, private keys, private extended keys, vault keys and wallet handles stay inside the trusted key/vault boundary
- chain adapters never receive secrets or secret-bearing objects
- UI never holds secrets and never owns transaction authority or signing policy

## Security notes

- Merged 2026-12-24: `apps/android` is the full Bawa Android wallet (Kotlin 2.0.21, AGP 8.9.3, Gradle 8.11.1, compile/target SDK 36, minSdk 26), replacing the watch-only starter. Starter-era records (13/14 screens, 381 tests, `:core` module, wdk-starter UI, create NOT_SUPPORTED) are history.
- Trust Wallet Core 4.8.4 AAR + proto JAR in `apps/android/app/libs/` (SHA-256 pinned in `app/libs/PROVENANCE.md`). The Android 4.8.4 / web 4.11.1 split is the recorded owner decision; no 4.11.x Android AAR is claimed.
- Vault: Argon2id KDF, Keystore AES-GCM envelope, StrongBox when available, biometric CryptoObject unlock, auto-lock. No backend, no analytics, no embedded API keys; keyless public endpoints only.
- Evidence: unit 3,863 `@Test` / 0 failed / 13 skipped, lint and assembleDebug green on the build machine and in CI; full gate `apps/android/scripts/verify.sh`. Canonical skill: `.agents/skills/perfect-android-wallet/SKILL.md`; state/stack: `apps/android/README.md`.

## Verification requirements

- unit tally stated before the run and hit exactly (3,863 `@Test`, 464 files)
- lintDebug green with the checked-in baseline and `abortOnError`
- assembleDebug green (arm64 split + universal APK) with the pinned debug certificate attested
- `apps/android/scripts/verify.sh` full gate green, including frozen-four hashes and the secret scan self-test
- no secret reaches adapters, UI state, logs or telemetry; seed never leaves the device
- androidTest and funded mainnet checks named NOT-RUN until they run

## Sources

- `apps/android/README.md`
- `apps/android/ARCHITECTURE.md`
- `apps/android/CODEBASE-GUIDE.md`
- `.agents/skills/perfect-android-wallet/SKILL.md`
- `docs/BUILD-WITH-PROMPTS.md`
- and-04-custom-compose
