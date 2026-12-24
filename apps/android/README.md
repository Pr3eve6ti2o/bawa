# Bawa Android starter (watch-only)

This is a watch-only Android wallet built on the UI layer of the Tether WDK Starter Kotlin foundation
(Apache-2.0, pinned at `a4fa2172`; see [upstream notes](../../templates/android/UPSTREAM.md)).
It validates extended public keys; it never generates, stores or displays a mnemonic, seed, private key,
private extended key, vault key or data key. Addresses are derived on-device (Step 6, `f0a85aa`, merged `5d0bdc0`): the Trust Wallet
Core 4.8.4 AAR is wired into :core (Step 4, `f9f312b`) and `CoreAddressDeriver` derives index-0 addresses
from the imported extended public keys behind the engine's fixture gate. Both former limits are
closed: the on-device fixture gate passed on emulator p1c (API 35) in the Phase 1 verification
(2026-12-01), and the Add-button acceptance path works on-device (verified in the same run; the
earlier TCG-emulation tap problem does not reproduce there).

## Layout (Phase 2 makeover)

Rabby Mobile + WDK, per the layout study: **no bottom tab bar** — a single home
screen with a **fixed bottom action row** (Send / Receive / Activity, pinned above the navigation bar),
stack navigation for everything else, and a single-screen state machine for Welcome → Create → Import.
The 13-screen contract is unchanged; only the navigation container differs from web. (AssetList was removed in fix-audit-3, 1D-F07: it was unreachable — no navigation path ever produced it — and Portfolio already renders the asset list inline, so AssetDetail's parent is Portfolio.)

- **Home (Portfolio):** header (Portfolio + Mainnet badge + lock) → portfolio hero (total, hide-balance
  toggle, freshness note) → **Popular chains strip** (BTC, ETH, TRX, TON in canonical order, each a
  shortcut to its asset detail; TON shown as not supported; "All networks" → Networks) → asset list.
  The list scrolls between the header and the pinned row.
- **Asset detail:** header → balance → **sticky Send/Receive row** (MetaMask asset-sticky-actions) →
  derivation path → recent transactions.
- **Receive:** a **per-network address list** (Phantom + OKX): one row per network with its key and
  derivation path; tapping a row selects that chain. The selected chain's deposit address is shown
  with its QR code (Step 6).
- **Create:** a **risk-check first step** (Rabby risk-check → display): the phrase is shown once and
  never stored online, stated before any instruction appears.
- **Send:** the review step gains Rabby-style **risk rows** (explicit chain label, full recipient, fee)
  — layout only, no risk scoring invented, and no send flow behind it.
- **Transactions:** the Track function lives here — the **lookup form comes first**, guide second.
- **Tokens:** Bawa Balanced direction-04 (`ui/BawaTheme.kt`), the same tokens as web adapted for the
  dark Android shell: background `#0B1326`, surface `#11172B`, raised `#243454`, border `#263454`,
  text `#EFF2FC`, muted `#AAB5D1`, accent violet `#8B7CFF` (primary on dark), primary-solid `#6258D9`
  for filled buttons with white text. Chain tints: BTC `#F7931A`, ETH `#627EEA`, TRX `#FF0013`. (Update 2026-11-27, docs/DECISIONS.md §34: the owner picked style B — polished financial — as the wallet's direction; these direction-04 tokens are still in code pending the Android style pass.)
- **Navigation:** `WalletViewModel` keeps a back stack — `navigate()` pushes, `goBack()` pops (system
  back included) and falls back to each screen's fixed parent when the stack is empty.

## Build / test / run

- Gradle 8.7 (wrapper), AGP 8.6.0, Kotlin 1.9.22, JVM 17.
- Compose BOM 2024.02.00, Material 3, ZXing core 3.5.3 (QR display + scanner).
- `compileSdk 35`, `minSdk 33`, `targetSdk 35`.

Google's official minimum-AGP table requires at least AGP 8.6.0 for API level 35, and this repo pins AGP 8.6.0 (upgraded 2026-12-02 from 8.2.2, which needed `android.suppressUnsupportedCompileSdk=35` to build at all — the suppress flag is removed with the upgrade). AGP 8.6.0's Gradle and JDK requirements are met: Gradle 8.6 minimum (repo: 8.7) and JDK 17 (repo: 17).

The Kotlin docs' fully-supported range for KGP 1.9.20–1.9.25 (including this repo's Kotlin 1.9.22) is Gradle 6.8.3–8.1.1 and AGP 4.2.2–8.1.0. The repo's Gradle 8.7 and AGP 8.6.0 exceed those maxima; the docs say newer versions "usually work" but may print deprecation warnings or leave new features unavailable. The recorded build passed, so this is a support-range caveat, not a failure.

- Package and `applicationId`: `com.bawa.wallet`; version: `0.1.0`.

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

- Import one extended public key (xpub) per supported chain: BTC, ETH and TRX. Keys are validated before being saved.
- Pure-Kotlin validation covers Base58Check decoding and checksum verification, private extended-key rejection, a per-chain version allow-list and secp256k1 point validation. BTC SegWit validation accepts taproot (bc1p, Bech32m) as well as v0 (bc1q, Bech32).
- On-device address derivation (Step 6): `CoreAddressDeriver` derives the index-0 address from the imported xpub through the Trust Wallet Core 4.8.4 AAR, behind the engine's fixture gate (a passed gate is cached; a failed gate is retried after 60 s). TON has no xpub, so the engine refuses it and the answer is Unavailable, never an invented address.
- Live balances, prices and transaction history (Steps 5–6) over keyless public sources: EVM `eth_getBalance` and ERC-20 `balanceOf` swept across the chain's registry RPCs with an `eth_chainId` check, Solana `getBalance`, SPL balances via `getAccountInfo` on the pure-PDA derived ATA (`SolanaAddress.kt`, oracle-verified against @solana/spl-token), TRON Trongrid → PublicNode, TON TonCenter → TonAPI, Jetton balances via TonAPI (a missing jetton wallet 404s to an exact zero), BTC/LTC Esplora, DOGE SoChain → BlockCypher. Prices come from CoinGecko (ADR-0007) with CoinLore/Coinbase/DexScreener fallbacks. ETH history reads Routescan; every other EVM chain uses its probed keyless indexer. TON lookup by hash resolves through TonAPI (`/v2/blockchain/transactions/{hash}`); TON watch-only import is unsupported.
- Receive shows the derived deposit address with its QR code, and a scanner (Step 6) reads QR codes into the receive-check card, re-checking the camera permission on every resume. Send takes a scanned recipient (sending itself is not implemented). QR scanning is implemented (Step 5 Lane C, `78d5475`, CameraX + error-correction M) and wired into Receive/Send; the on-device camera check ran on emulator p1c (API 35) in the Phase 1 verification (2026-12-01).
- OS-level deep links (§75 (9), closed in §76): tapping a payment link in another app — `bitcoin:` / `litecoin:` / `dogecoin:` (BIP-21), `ethereum:` (EIP-681), `solana:` (Solana Pay), `ton://transfer/` — opens the app and prefills Send exactly as a QR scan of the same text would (parsed recipient + amount / chain / token, or the verbatim text when the URI does not parse). `tron:` is not handled, as on the web. A link never sends anything. Wiring: intent-filters in `AndroidManifest.xml` (`singleTop`, handled in `onCreate` + `onNewIntent`), the scheme gate in `ui/scanner/DeepLink.kt`, routing in `WalletViewModel.onDeepLink`.
- Explorer links on history (§75 (7); §76 closed it for 2 chains, recorded-blocked for 4): Avalanche and Mantle transaction records now link out to their real explorers (`snowscan.xyz`, `mantlescan.xyz` — both verified live 2026-11-30 against a real Routescan transaction hash). They were two of the six null-explorer chains whose history already flowed through Routescan but whose explorer base was null. The other four (BSC, opBNB, Metis, Fantom) still have no explorer link: they have no keyless history indexer at all (Routescan "chain not supported"; Etherscan V2 refuses BSC on the free tier, 502s opBNB, and does not list Metis/Fantom — re-probed 2026-11-30), so no transaction record exists to attach a link to; a link needs an indexer first (owner decision: Etherscan API key or another indexer).
- The 14 welcome, portfolio and management screens show explicit unavailable states with reasons where functionality is missing; a zero-value holding shows $0.00, never "Price unavailable".
- The Mainnet badge marks mainnet screens; the Testnet badge appears only on testnet rows. Mainnet is the primary target (ADR-0003).

## What is mock or unavailable

- **On-device fixture gate:** passed on emulator p1c (API 35) in the Phase 1 verification (2026-12-01). Derivation is bound to the AAR and covered by JVM unit tests (381 tests, `./gradlew testDebugUnitTest`, re-counted and re-executed 2026-12-03 on the merged fix-audit-3 tree, final re-pin pass — 354 app + 27 core across 32 files; was 335 at the fix-audit-3-b tip, fix-audit-3 Lane B; was 318 at main `0a1963f2`, fix-audit-2 Lane A; was 295 at `41091d58`).
- **Add-button acceptance path:** verified working on-device (emulator p1c, Phase 1 verification, 2026-12-01) and covered by the Robolectric `ImportWalletAddButtonTest`.
- **Balances, prices and transaction history:** live where a keyless source covers the chain — balances on 66 of the 87 chains, history on 26 (chainSupport ground truth, 2026-12-02; the 87 is the bundled registry size, not live coverage and not the current web registry). 174 RPCs, 75 explorers, 22 tokens bundled. The bundled registry copy is stale (checked 2026-12-24): generated 2026-12-03 with 87 chains, 4 testnets and 22 tokens, while the canonical `registry/` export regenerated 2026-12-17 has 95 chains, 56 testnets, 191 RPC endpoints and 23 tokens. The 8 chains added 2026-12-09 are not in the app; see [DATA-LAYER.md](DATA-LAYER.md) for the refresh procedure. Only BTC, ETH and TRX are importable (`DerivationPolicy.watchOnlyChains`); the other chains are derive/receive only in the app. A chain with no keyless source answers Unavailable with the reason, never $0.00 and never an invented balance. TON history falls back to TonAPI when TonCenter is down.
- **Sending, signing and broadcast:** not implemented as a user flow. The engine holds a frozen-payload signer (`CoreWalletEngine.signFrozenPayload`) and the transaction-construction code that feeds it (`PayloadBinding` builds the signing input from a frozen payload) — reachable from the engine interface, but no send flow calls it; there is no broadcast anywhere.
- **Wallet creation on-device:** unavailable in the app. The engine can create a wallet (`CoreWalletEngine.createWallet`), but no screen wires it: use [tools/make_wallet.py](../../tools/make_wallet.py) or [tools/hdwallet-gen/generate.js](../../tools/hdwallet-gen/generate.js) outside the app, then import only an extended public key.
- **TON:** generation-only in repository policy; unsupported by the Android starter. The Receive screen says so on its TON card, and derivation refuses TON.
- **Confirmation thresholds:** recorded policy, not live checks. `DerivationPolicy` pins the thresholds (BTC 6, ETH finalised + 12 extra, TRX 19/27, TON 1); no code enforces them against live blocks.

The WDK starter's `wdk-core-kotlin` engine lives outside the starter repo, and the starter does not
build with it. We did not adopt that engine. The local draft's vault, signing, broadcast and adapter
code was not adopted either.

`core/DerivationPolicy.kt` records the following policy metadata. Derivation itself runs on-device
(Step 6); the confirmation thresholds are policy, not live checks.

| Chain | Declared derivation path | Confirmation policy |
| --- | --- | --- |
| BTC | `m/84'/0'/0'/0/i` | 6 |
| ETH | `m/44'/60'/0'/0/i` | Finalised + at least 12 extra |
| TRX | `m/44'/195'/0'/0/i` | 19 of 27 |
| TON | Generation-only; unsupported | 1 |

## Security notes

- The validator receives public extended-key input only, never secrets. Keep all secret material outside the app.
- Imported xpubs are saved unencrypted in app-private SharedPreferences (`data/WalletStore.kt`, `MODE_PRIVATE`) so they survive restart. They are public keys only, but treat them as privacy-sensitive: anyone with the xpub can derive the account's addresses.
- Lock is a UI state only, not a security boundary.
- No secrets reach telemetry or any provider: there is no telemetry. Providers are keyless public APIs only (CoinGecko, registry RPCs and indexers); no API key is sent.
- The app requests `INTERNET` permission (declared in `AndroidManifest.xml` since Step 3, for the Step 5 network stack). The app makes read-only network calls for balances, prices and history; nothing here signs, sends or broadcasts.
- Backups disabled (T47): `android:allowBackup="false"` — wallet data must never
  leave the device in a cloud or adb backup.
- Screenshots blocked (T47): `MainActivity` sets `FLAG_SECURE`, so receive QR codes
  and xpubs do not appear in screenshots, screen recordings or recent-apps
  thumbnails. UI hardening only — the starter holds no secrets.
- Network posture explicit (T47): `res/xml/network_security_config.xml` forbids
  cleartext traffic. All providers are HTTPS; the file exists so no network addition can silently re-enable cleartext.
- Mainnet is the primary target (ADR-0003); testnet is secondary/testing. Testnet code and restrictions are kept, not deleted.

## File map

Paths below are relative to `app/src/main/java/com/bawa/wallet/` unless noted.

- `ui/` — vendored WDK UI components, plus `BawaTheme.kt` (Bawa Balanced tokens + theme — direction-04 tokens still in code; style B picked 2026-11-27, §34, not yet applied to the Android theme).
- `ui/screens/` — 13 screens in `WelcomeScreens.kt`, `PortfolioScreens.kt` and `ManagementScreens.kt`.
- `ui/WalletViewModel.kt` — xpub state backed by `data/WalletStore.kt` (SharedPreferences), UI-only locking, navigation back stack, hide-balance toggle, live-data refresh (balances, prices, history, totals).
- `ui/LiveDataFormatting.kt` — pure display formatting for live data (amounts, USD values, totals).
- `ui/scanner/QrCodeScanner.kt` — camera scanner with permission handling.
- `ui/scanner/PaymentUri.kt` — payment-URI parsing (BIP-21 / EIP-681 / Solana Pay / TON), ported from the web parser.
- `ui/scanner/DeepLink.kt` — OS-level deep-link scheme gate (`bitcoin:` / `litecoin:` / `dogecoin:` / `ethereum:` / `solana:` / `ton://transfer/`), routed by `WalletViewModel.onDeepLink`.
- `data/` — `LiveBalanceRepository.kt` (native + token balances), `LiveHistoryRepository.kt` (transaction history + lookup), `ChainRegistry.kt` / `TokenRepository.kt` (bundled registry export), `AddressDeriver.kt` (on-device derivation behind the fixture gate), `RegistryModels.kt`, `LiveDataHelpers.kt`.
- `data/network/` — `HttpTransport.kt` (OkHttp transport: 2xx, User-Agent, 1 MiB body cap, 30 s call timeout) and `PriceRepository.kt` (CoinGecko + fallbacks).
- `core/` (`apps/android/core/`, the `:core` module) — Trust Wallet Core 4.8.4 AAR (`core/libs/wallet-core-4.8.4.aar`), `CoreWalletEngine.kt`, pure-Kotlin validation in `Validation.kt`, derivation and confirmation policy in `DerivationPolicy.kt`, `TonConfig.kt`.
- `MainActivity.kt` — Android entry point; system back follows the ViewModel back stack.

## Evidence

- `./gradlew testDebugUnitTest`: 335 tests, 0 failures (fix-audit-3 Lane B, 2026-12-02, fix-audit-3-b tip — testDebugUnitTest 317/317 + testReleaseUnitTest 317/317 + core testDebugUnitTest 18/18; was 318 at main `0a1963f2`, fix-audit-2 Lane A; 295 at Phase 4 Lane 4C, 2026-12-01; 267 at the Phase 1 tip).
- Debug APK (`app-debug.apk`, 133,621,048 bytes, Phase 4 Lane 4C build, 2026-12-01, `./gradlew assembleDebug`).
- Build and emulator evidence live in [docs/android-evidence.md](../../docs/android-evidence.md); the fixture gate passed on-device, the Add-button acceptance path is verified, and the on-device camera check ran (all emulator p1c, API 35, Phase 1 verification, 2026-12-01).
