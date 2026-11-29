# Bawa Android starter (watch-only)

This is a watch-only Android wallet built on the UI layer of the Tether WDK Starter Kotlin foundation
(Apache-2.0, pinned at `a4fa2172`; see [upstream notes](../../templates/android/UPSTREAM.md)).
It validates extended public keys; it never generates, stores or displays a mnemonic, seed, private key,
private extended key, vault key or data key. Addresses are derived on-device through `CoreAddressDeriver` (Trust Wallet Core 4.8.4 AAR, wired into :core in Step 4, `f9f312b`; wired into the UI in Step 6, `f0a85aa`, merged `5d0bdc0`), but on-device derivation has never been exercised end to end (the on-device fixture gate has never run).

## Layout (Phase 2 makeover)

Rabby Mobile + WDK, per the layout study (`FINDINGS.md` §4.5/§8): **no bottom tab bar** — a single home
screen with a **fixed bottom action row** (Send / Receive / Activity, pinned above the navigation bar),
stack navigation for everything else, and a single-screen state machine for Welcome → Create → Import.
The 14-screen contract is unchanged; only the navigation container differs from web.

- **Home (Portfolio):** header (Portfolio + Testnet badge + lock) → portfolio hero (total, hide-balance
  toggle, freshness note) → **Popular chains strip** (BTC, ETH, TRX, TON in canonical order, each a
  shortcut to its asset detail; TON shown as not supported; "All networks" → Networks) → asset list.
  The list scrolls between the header and the pinned row.
- **Asset detail:** header → balance → **sticky Send/Receive row** (MetaMask asset-sticky-actions) →
  derivation path → recent transactions.
- **Receive:** a **per-network address list** (Phantom + OKX): one row per network with its key and
  derivation path; tapping a row selects that chain.
- **Create:** a **risk-check first step** (Rabby risk-check → display): the phrase is shown once and
  never stored online, stated before any instruction appears.
- **Send:** the review step gains Rabby-style **risk rows** (explicit chain label, full recipient, fee)
  — layout only, no risk scoring invented.
- **Transactions:** the Track function lives here — the **lookup form comes first**, guide second.
- **Tokens:** Bawa Balanced direction-04 (`ui/BawaTheme.kt`), the same tokens as web adapted for the
  dark Android shell: background `#0B1326`, surface `#11172B`, raised `#243454`, border `#263454`,
  text `#EFF2FC`, muted `#AAB5D1`, accent violet `#8B7CFF` (primary on dark), primary-solid `#6258D9`
  for filled buttons with white text. Chain tints: BTC `#F7931A`, ETH `#627EEA`, TRX `#FF0013`. (Update 2026-11-27, docs/DECISIONS.md §34: the owner picked style B — polished financial — as the wallet's direction; these direction-04 tokens are still in code pending the Android style pass.)
- **Navigation:** `WalletViewModel` keeps a back stack — `navigate()` pushes, `goBack()` pops (system
  back included) and falls back to each screen's fixed parent when the stack is empty.

## Build / test / run

- Gradle 8.7 (wrapper), AGP 8.2.2, Kotlin 1.9.22, JVM 17.
- Compose BOM 2024.02.00, Material 3, ZXing core 3.5.3 (QR display only).
- `compileSdk 35`, `minSdk 33`, `targetSdk 35`.

Google's official minimum-AGP table requires at least AGP 8.6.0 for API level 35, so this repo's AGP 8.2.2 with `compileSdk 35` is not officially supported. The build proceeds only because `apps/android/gradle.properties` sets `android.suppressUnsupportedCompileSdk=35`; the recorded `./gradlew assembleDebug` exited 0, so this suppressed-unsupported combination works in practice, rather than being a build failure. AGP 8.2.2's Gradle and JDK requirements are met: Gradle 8.2 minimum (repo: 8.7) and JDK 17 (repo: 17). The supported path is to upgrade AGP to 8.6.0 or newer, accounting for that version's Gradle/JDK requirements.

The Kotlin docs' fully-supported range for KGP 1.9.20–1.9.25 (including this repo's Kotlin 1.9.22) is Gradle 6.8.3–8.1.1 and AGP 4.2.2–8.1.0. The repo's Gradle 8.7 and AGP 8.2.2 exceed those maxima; the docs say newer versions "usually work" but may print deprecation warnings or leave new features unavailable. The recorded build passed, so this is a support-range caveat, not a failure.

- Package and `applicationId`: `com.bawa.wallet`; version: `0.1.0.

Use JDK 17 and an Android SDK with platform 35, build-tools 35.0.0, platform-tools, the emulator and
the `system-images;android-35;google_apis;x86_64` system image. The VM toolchain is installed outside
the repo; [docs/android-evidence.md](../../docs/android-evidence.md) records the exact paths.
`JAVA_HOME` must point at a JDK 17 and `ANDROID_HOME` at the SDK.

We use Gradle 8.7 because it is the foundation's wrapper. The local draft's 8.9 is unproven.
(Update 2026-11-28, docs-audit-b: Step 4, f9f312b, built the Trust Wallet Core 4.8.4 AAR from source and wired it into `:core`; the "non-existent AAR" premise no longer holds.)

From the repository root, substitute your toolchain paths:

~~~sh
export JAVA_HOME=/path/to/jdk-17
export ANDROID_HOME=/path/to/android-sdk
cd apps/android
./gradlew assembleDebug
./gradlew testDebugUnitTest
~~~

Start an API 35 emulator using the image above, then install from `apps/android`:

~~~sh
./gradlew installDebug
~~~

Open the installed app from the emulator's launcher.

## What works

- Import one extended public key (xpub) per supported chain: BTC, ETH and TRX. Keys are validated before being stored in memory.
- Pure-Kotlin validation covers Base58Check decoding and checksum verification, private extended-key rejection, a per-chain version allow-list and secp256k1 point validation.
- Portfolio, AssetList, AssetDetail, Receive and History show live balances, prices and history (Steps 5–6, 2026-11-28); screens whose functions are still unimplemented show explicit mock or unavailable states.
- Receive shows the derived address + QR and opens the scanner (Step 6, `f0a85aa`, via `CoreAddressDeriver`); Send takes a scanned recipient (sending itself is not implemented).
- QR scanning is implemented (Step 5 Lane C, `78d5475`, CameraX + error-correction M) and wired into Receive/Send; the on-device camera check has never run.

## What is mock or unavailable

- **On-device address derivation:** wired, unproven end to end. The Trust Wallet Core 4.8.4 AAR is wired into :core (Step 4, f9f312b; ENGINE_BINDING_AVAILABLE true) and `CoreAddressDeriver` is wired into the UI (Step 6, `f0a85aa`), but on-device derivation has never been exercised (the on-device fixture gate has never run).
- **Balances, prices and transaction history:** live (Steps 5–6, 2026-11-28). Live prices (Lane A, `5934887`, CoinGecko / DexScreener / TonAPI / CoinLore / Coinbase), live balances + history (Lane B, `66f1708`) and the QR scanner (Lane C, `78d5475`) are implemented and wired into the UI (Step 6, `f0a85aa`, merged `5d0bdc0`); 148 unit tests pass. History covers only the keyless-indexer chains; SPL/Jetton balances read Unavailable by design; TON watch-only import is unsupported.
- **Sending, signing and broadcast:** not implemented. There is no signing code.
- **Wallet creation on-device:** unavailable. Use [tools/make_wallet.py](../../tools/make_wallet.py) or [tools/hdwallet-gen/generate.js](../../tools/hdwallet-gen/generate.js) outside the app, then import only an extended public key.
- **TON:** generation-only in repository policy; unsupported by the Android starter.

The WDK starter's `wdk-core-kotlin` engine lives outside the starter repo, and the starter does not
build with it. We did not adopt that engine. The local draft's vault, signing, broadcast and adapter
code was not adopted either.

`core/DerivationPolicy.kt` records the following policy metadata. These are not implemented
on-device derivations or live confirmation checks.

| Chain | Declared derivation path | Confirmation policy |
| --- | --- | --- |
| BTC | `m/84'/0'/0'/0/i` | 6 |
| ETH | `m/44'/60'/0'/0/i` | Finalised + at least 12 extra |
| TRX | `m/44'/195'/0'/0/i` | 19 of 27 |
| TON | Generation-only; unsupported | 1 |

## Security notes

- The validator receives public extended-key input only, never secrets. Keep all secret material outside the app.
- Imported xpubs live in memory only in `ui/WalletViewModel.kt`; they are not persisted. Treat them as privacy-sensitive public data.
- Lock is a UI state only, not a security boundary.
- No secrets reach telemetry or any provider: there is no telemetry, and the Step 5 providers (CoinGecko, DexScreener, TonAPI, CoinLore, Coinbase) receive public price/balance/history requests only — no keys, no secrets.
- The app requests `INTERNET` permission (declared in `AndroidManifest.xml` since Step 3) and now makes network calls to the Step 5 providers over HTTPS only.
- Backups disabled (T47): `android:allowBackup="false"` — wallet data must never
  leave the device in a cloud or adb backup.
- Screenshots blocked (T47): `MainActivity` sets `FLAG_SECURE`, so receive QR codes
  and xpubs do not appear in screenshots, screen recordings or recent-apps
  thumbnails. UI hardening only — the starter holds no secrets.
- Network posture explicit (T47): `res/xml/network_security_config.xml` forbids
  cleartext traffic. The app makes network calls to the Step 5 providers; the file
  exists so no network addition can silently re-enable cleartext.
- Testnet only by policy; mainnet is out of scope.

## File map

Paths below are relative to `app/src/main/java/com/bawa/wallet/`.

- `ui/` — vendored WDK UI components, plus `BawaTheme.kt` (Bawa Balanced tokens + theme — direction-04 tokens still in code; style B picked 2026-11-27, §34, not yet applied to the Android theme).
- `ui/screens/` — 14 screens in `WelcomeScreens.kt`, `PortfolioScreens.kt` and `ManagementScreens.kt`.
- `ui/WalletViewModel.kt` — in-memory xpub state, UI-only locking, navigation back stack, hide-balance toggle, plus live-data refresh (`refreshLiveData`, `liveAvailable`, `requestRefresh`, Step 6).
- `data/` — live repositories (`LiveBalanceRepository.kt`, `LiveHistoryRepository.kt`, `network/PriceRepository.kt`) and `CoreAddressDeriver` (`AddressDeriver.kt`, Step 5–6).
- `core/` — pure-Kotlin validation in `ExtendedKeyValidator.kt`; derivation and confirmation policy in `DerivationPolicy.kt`.
- `MainActivity.kt` — Android entry point; constructs the three repositories and `CoreAddressDeriver(CoreWalletEngine())` (Step 6).

## Evidence

The unit tests run on the JVM with `./gradlew testDebugUnitTest` — 148 tests pass at Step 6 (2026-11-28, merged `5d0bdc0`). Build and emulator evidence
live in [docs/android-evidence.md](../../docs/android-evidence.md); they do not establish on-device
address derivation support (the on-device fixture gate and the on-device camera check have never run).
