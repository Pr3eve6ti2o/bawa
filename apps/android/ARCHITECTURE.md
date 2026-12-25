# Bawa wallet (Android) — architecture

Current as of 0.11.0 / versionCode 66 (2026-12-24 merge into the Bawa
repo as `apps/android`, package `com.bawa.wallet`). Earlier versions of
this file described 0.10.1; `CODEBASE-GUIDE.md` is the full map and the
canonical skill is `.agents/skills/perfect-android-wallet/SKILL.md`.

## Shape

```text
Compose UI (49 files in `ui/screens/`, HouseKit + Theme tokens, pure *Policy logic)
  -> WalletViewModel / AppRoot (single-screen state machine)
  -> services: send, swap, history, prices, market, nft, positions,
     approvals, discover, accounting
  -> chains (29 EVM built-ins + custom networks) + nonevm RPC clients
     (BTC/SOL/UTXO/Cosmos/TON/Tron/Sui/Aptos/XRP/NEAR/Stellar/
      Algorand/Polkadot/Cardano from one mnemonic)
  -> engine: Trust Wallet Core 4.8.4 bridge (app/libs, SHA-256 pinned)
  -> vault: Argon2id, Keystore AES-GCM envelope, StrongBox if
     available, biometric CryptoObject, auto-lock
  -> data: Room 2.6.1 (schema v9 exported), prefs
  -> net: HouseHttp (OkHttp), certificate pins enforced for
     mainnet.base.org + arb1.arbitrum.io (review 25 Mar 2027),
     public endpoints
```

No backend, no analytics, no embedded API keys; public endpoints only, with two named exceptions: OpenSea reads use a per-device minted instant key (minted on the device, not embedded), and one Alchemy public endpoint (World Chain) is used keylessly. Network surface is
public endpoints: chain RPCs, swap aggregators
(LI.FI/Kyber/Jupiter class), explorers/indexers (Blockscout class),
market/price legs (DexScreener/GeckoTerminal class). The in-app
browser is https-only: Discover catalogue DApp links and NFT marketplace buy pages get a token-bound EIP-1193 provider bridge, and the provider follows https navigation within that visit. A repeat connect to an origin with a persisted per-origin permission is silent; sign/transaction approval is required every time. Arbitrary typed addresses, Learn and explorer pages are view-only with no bridge. WalletConnect is absent and
refused. Certificate pins are enforced for two hosts
(`mainnet.base.org`, `arb1.arbitrum.io`; leaf + intermediate pins,
review by 25 Mar 2027, fail-open after); every other host is unpinned.

## Stack

Kotlin 2.0.21, AGP 8.9.3, Gradle wrapper 8.11.1, Compose BOM
2024.12.01 + Material3, compile/target SDK 36, minSdk 26, Java/Kotlin
target 17, English-only resources. WorkManager, kotlinx-serialization/
coroutines, Coil, CameraX + ML Kit barcode, ZXing + qrcode-kotlin,
Bouncy Castle 1.85, protobuf-javalite, Biometric. Versions in
`gradle/libs.versions.toml`; dependency locking on; lint baseline with
`abortOnError`; Spotless/ktlint configured only, not in the gate.
Repositories: google, mavenCentral, jitpack (supply-chain note: jitpack
is a third-party build service — a candidate for removal, recorded
here so it is a decision, not an accident).

## Safety surfaces

Frozen four (byte-identical across batches, enforced by
`scripts/verify.sh` stage 0): `send/TxFinality.kt`,
`ui/screens/Defense.kt`, `ui/DefensePolicy.kt`, `ui/SuccessBeat.kt`.
The 2026-12-24 merge re-pinned their hashes once, because the package
rename changed their bytes; any later change is a STOP.

Manifest: 5 permissions (INTERNET, VIBRATE, CAMERA, POST_NOTIFICATIONS,
DETECT_SCREEN_CAPTURE), `allowBackup=false`, cleartext off, network
security config. Debug signing is a pinned public debug identity;
release signing is owner-held and unsigned in-tree by design.

## Stated limits

ZEC receive-only. BTC broadcast unproven. Keyless endpoints can
rate-limit or vanish; failures surface per-row, never as false zeros.
No funded mainnet proof is claimed for the merge; unit (3,863),
lint and assemble gates plus androidTest (1,358, device/emulator) are
the evidence ladder. Android counts are this app's own — the web
wallet's 95-chain registry is a different app.

## Build

JDK 17 + SDK 36 (`ANDROID_HOME`). `./gradlew :app:testDebugUnitTest`,
`:app:lintDebug`, `:app:assembleDebug`, or the full gate
`bash scripts/verify.sh`. See `README.md`.
