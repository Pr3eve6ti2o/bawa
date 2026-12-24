# ai/prompts/create-android-wallet.md

Request: Create an Android wallet — the full Bawa Android wallet in `apps/android`.
Current state: merged 2026-12-24 (`com.bawa.wallet`, Bawa wallet, 0.11.0/versionCode 66). On-device create/import/restore, vault, send, swap, history, prices, NFTs, approvals and watch-only are implemented; the watch-only starter and its planner `create` rejection are retired.
Read: `AGENTS.md`.
Read: `WALLET_BUILDER.md`.
Read: `.agents/skills/perfect-android-wallet/SKILL.md` (canonical Android skill) and `apps/android/README.md` (state/stack/build).
Profile: `registry/profiles.json` entry `android-wallet` (run `node scripts/validate-registry.mjs` to re-check).

- UI: custom Jetpack Compose (HouseKit/Theme tokens, 49 screens, Material3), foundation `and-04-custom-compose`.
- Stack: Kotlin 2.0.21, AGP 8.9.3, Gradle 8.11.1, compile/target SDK 36, minSdk 26, JDK 17. Trust Wallet Core 4.8.4 AAR in `apps/android/app/libs/` (SHA-256 pinned).
- Chains: 29 EVM built-ins plus custom networks; non-EVM from one mnemonic (BTC, SOL, UTXO family, Cosmos, TON, Tron, Sui, Aptos, XRP, NEAR, Stellar, Algorand, Polkadot, Cardano). Android counts are its own; never quote the web registry's 95 chains for Android.
- Build/verify from `apps/android`: `./gradlew :app:testDebugUnitTest` (3,858 `@Test`), `:app:lintDebug`, `:app:assembleDebug`, full gate `bash scripts/verify.sh` (`ANDROID_HOME` with platform 36).

Limits to state, never upgrade: ZEC receive-only; BTC broadcast unproven; androidTest (1,358 `@Test`) needs a device/emulator and is NOT-RUN for the merge; no funded mainnet proof claimed for the merge; WalletConnect absent; release signing owner-held.
