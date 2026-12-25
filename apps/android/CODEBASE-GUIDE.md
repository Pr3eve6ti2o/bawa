# Bawa wallet — Codebase Guide

> **2026-12-24 merge (canonical):** this codebase is now the Bawa
> Android wallet at `apps/android` in the Bawa repo — package
> `com.bawa.wallet`, app name Bawa wallet, 0.11.0 / versionCode 66.
> Paths below that name the old standalone tree map to `apps/android/`;
> machine names and external-model routes in the historical text are
> superseded (hands-on Muse only for Bawa). Current state, stack and
> gates: `README.md` + `ARCHITECTURE.md` in this folder. Canonical
> skill: `.agents/skills/perfect-android-wallet/SKILL.md` (repo root).
> Historical version tallies below are programme history, not the
> current claim (unit 3,863 `@Test`, androidTest 1,358 `@Test`,
> 29 EVM built-ins). Historical folders named below
> (`continuation/`, programme ledgers) are not in this repo.
>
> **Stale-map banner (2026-12-25 reverification):** the body below is
> programme history; package/file counts in it are stale. Current
> Kotlin file counts: `ui` 153 (incl. 49 files in `ui/screens/`),
> `swap` 24, `market` 19, `nonevm` 39, `nft` 7, `net` 6, `history` 18,
> `data` 16, `dapp` 8. No `values-es` (English-only resources).
> Licence audit: 40 declared dependencies mapped (not transitive
> closure). NFT readable 18/29 built-ins. Browser: Discover catalogue DApp links and NFT marketplace buy pages get a token-bound EIP-1193 provider bridge, and the provider follows https navigation within that visit. A repeat connect to an origin with a persisted per-origin permission is silent; sign/transaction approval is required every time. Arbitrary typed addresses, Learn and explorer pages are view-only with no bridge.
> Keyless: no embedded API keys; public endpoints only, with two named exceptions: OpenSea reads use a per-device minted instant key (minted on the device, not embedded), and one Alchemy public endpoint (World Chain) is used keylessly. Certificate pins enforced for two hosts
> (`mainnet.base.org`, `arb1.arbitrum.io`; leaf + intermediate, review by
> 25 Mar 2027, fail-open after); every other host is unpinned.

Final state 20 Dec 2026: **0.10.37 / versionCode 59**,
mega 18h programme delivered post-floor (06:27 IST);
report `connect3h/FINAL-REPORT.md`. Unit tally 3,549
stated first, no single clean full run (live flakes
named in the report), lint EXIT0, APK sha256 359388a4...,
ClamAV OK, phone verdict owed. The header below is the
17 Dec interim state, kept as history.

The organised map of this codebase as it stands (tree
**0.10.16 / versionCode 38** in `version.properties`, continuation
batch 10, 17 Dec 2026 — interim APK in the thorough programme, 10h
floor ends 18 Dec 00:21 IST, final delivery only after the floor;
machine **the build machine** — the build machine stopped, historical references
only). Current proof as of 17 Dec: APK
`Bawa-Wallet-0.10.16.apk` 58,080,941 B, SHA-256
`fc067c306dd82548cfc414c9439b31c4d29b0de54763efc9e6fe795fde5b45e2`,
hash-verified local = the build machine (manifest 1,214 files,
`continuation/batch10-manifest.sha256`); unit forced XML tally
**2,982/2,982** (expected stated in `continuation/LEDGER.md`
before the run, hit exactly); `apps/android/scripts/verify.sh` GATE PASSED
(frozen four byte-identical, secret scan, SA-01 gate, lint);
install upgrade 0.10.15/code37 → 0.10.16/code38 Success, pid
alive, logcat FATAL 0; Maestro all-nav + More→NFTs→Back→More
PASS. EN/ES i18n parity **1408/1408** (1,386 strings + 22
plurals). NFT live matrix 17/29 built-ins readable; chart
exchange tier re-measured batch 9 (Coinbase ~708ms vs ~1,127ms
DEX sequence, Binance 451 this egress). Sources:
`continuation/THOROUGH-PLAN.md`, `continuation/LEDGER.md`,
`continuation/REPORT.md`, `continuation/findings/`.
Open Bawa decisions: OpenSea instant-key keep/remove;
EIP-1193 connecting vs view-only. WalletConnect removed (optional
recipe only); extras/owl removed — do not resurrect. Phone verdict
(Nord CE3) remains acceptance; historical crash root cause not
claimed fixed (batch 8 fixed the separate proven More-tab crash,
§10).
Companions: `README.md` (entry), `TIMELINE.md` (creation story),
`PROGRAMMES-INDEX.md` (programme folders in order),
`ARCHITECTURE.md` (system design),
`SECURITY-AUDIT.md` (audit + findings), `final/DOCS-LEDGER.md`.
Companion: `.agents/skills/perfect-android-wallet/SKILL.md` — the
agentic skill that encodes the law, design, architecture and
discipline (identical copy at
`~/workspace/custom-skills/perfect-android-wallet/SKILL.md`).
Read the skill first, this guide second, `AGENTS.md`
(project rules) and `design/DESIGN.md` + `design/screens.md` before
every screen. Paths/counts re-verified against the tree
17 Dec 2026; counts drift as programmes run — re-count, don't trust.

## 1. What this is

Native Android non-custodial crypto wallet. Single app module,
Kotlin + Jetpack Compose, package `com.bawa.wallet`,
minSdk 26 / compile+targetSdk 36. No backend, no analytics, no embedded
API keys. One seed, 29 EVM built-ins (Berachain+Fantom removed 0.10.4) + custom networks, and
non-EVM chains (BTC, SOL, UTXO family, Cosmos, TON, Tron, Sui,
Aptos, XRP, NEAR, Stellar, Algorand, Polkadot, Cardano).
330 Kotlin files in `app/src/main`, 357 unit-test files,
340 androidTest files at last count (17 Dec 2026, batch 10 docs); re-count, don't trust.
Browser tab is a DApps directory (`discover/` package) with links
loading in the in-app https-only WebView; WalletConnect is not in
the app (optional re-add recipe: skill §3, summary in §7 below).
Learn is live articles + search in-wallet. Home multichain rows are
unified (combined balance, detail highest-first), one coin list, no
zero-collapse. Error UX: `SendErrorPolicy` allowlist +
`ui/CleanErrors.kt` — no raw errors openly. No additional features
(removed 0.10.0). DEEP TEST 0.10.1 adds SPL add-by-mint, live chart
+ tiny prices, About in More, browser connect dialog, splash inset,
tap-to-copy phrase (owner override, sensitive clipboard only).

## 2. Root layout

| Path | What it is |
|---|---|
| `app/` | The Android app (only module). See §3. |
| `README.md`, `ARCHITECTURE.md`, `SECURITY-AUDIT.md` | Entry, architecture, security audit. |
| `TIMELINE.md` | Wallet creation story, in chapters (1–17 Dec 2026). |
| `PROGRAMMES-INDEX.md` | Index of every programme folder, in order, with shipped versions. |
| `final/` | Final-launch docs ledger + the external model docs fragments. |
| `continuation/` | Continuation/thorough batches 1–9 (0.10.7–0.10.15): `THOROUGH-PLAN.md`, `LEDGER.md`, `REPORT.md`, `findings/`, `shots/`, batch manifests. |
| `deeptest/`, `skill-test/`, `launch/`, `icon-qr/`, `recheck2/`, `learn-live/`, `price-fix/`, `dapps-icons/`, `nav-icons/`, `noob-hunt/` | 0.9.1–0.10.1 programme records (ledgers/reports/shots/fragments). |
| `AGENTS.md` | Project agent rules: laws, hard rules, safety invariant, screen loop. Read first. |
| `SPEC.md` | Original v1 spec (EVM-first). Historical; superseded in scope, not in safety rules. |
| `DESIGN.md` | Detailed shipped design system (root). |
| `design/` | `DESIGN.md` (governing summary, Google DESIGN.md format), `screens.md` (per-screen allowed text), `reference-notes.md`, `shots/`. Re-read before every screen. |
| `PRODUCT.md`, `PROFESSIONAL-PROGRAMME.md` | Product framing / programme plan. |
| `POINTERS.md` + `branches/` | Branch discipline: one record file per batch/branch (432 files, counted 17 Dec 2026). POINTERS indexes them. |
| `version.properties` | ONLY source of versionCode/versionName. Code monotonic, bump every shipped build. |
| `gradle/libs.versions.toml` | ONLY place dependency/plugin versions live. |
| `build.gradle.kts`, `settings.gradle.kts`, `gradlew` | Root build. Gradle wrapper 8.11.1 / JDK 17. |
| `scripts/` | `verify.sh` (the gate), `secret_scan.py` + allowlist, `dependency-licence-audit.py`, `reproduce.md/.sh`, `bip39-english.txt`. (`wc-dapp-peer.mjs` deleted with WalletConnect, 14 Dec 2026.) |
| `keystore/` | Pinned debug keystore. One keystore forever; release signing is owner-held, never here. |
| `Bawa-Wallet-<version>.apk` | Clean-named deliverable at root (arm64 split; a download losing `.apk` once read as a zip on the phone). Size + SHA-256 in the delivering programme's report. |
| `THIRD-PARTY-LICENSES.md`, `DEPENDENCY-LICENCES.md` | Licence attributions (Upstream MIT, Heroicons MIT, WalletCore Apache-2.0…). |
| `CHAIN-LOGO-MAPPING.md` | Chain/token icon mapping (trustwallet/assets). |
| `QA-REGISTER.md`, `QA2-REGISTER.md`, `QA2-REPORT.md` | QA passes: issues, dispositions. |
| `Dockerfile`, `fastlane/`, `metadata/`, `config/`, `.github/` | Reproducible-build / store-metadata / CI scaffolding. |
| `.agents/skills/perfect-android-wallet/` | The agentic skill (this programme's distillation). |
| `icon-src/`, `mascot/`, `design-assets*/`, `mk-assets/` | Icon conversion sources, owl/mascot art, design assets. |
| `tour*/` (72 dirs, counted 17 Dec 2026) | Historical capture tours per batch. Evidence, not code. |

Programme record folders (ledgers, reports, captures, fragments —
the checkpoint trail; tree is not a git repo):

| Folder | Programme |
|---|---|
| `audit-2026-12/` | Rebuild re-audit register (AUD-001…104). |
| `deep-level/` | DEEP-LEVEL audit + DEEP-FIX ledgers/reports, final APKs. |
| `upstream-data/` | UPSTREAM-DATA Phase A/B: licence gate, register, build ledger, tours, per-batch APKs. |
| `recheck/` | RECHECK: master checklist (2,168), verification ledger, report, tours. |
| `bugfix-ui/` | Bugfix + UI + full-test: plan, bug/UI ledgers, test matrix, report, tours. |
| `study/` | Shield/Scallop/OpenSea study + rebuild: report, bundles, captures. |
| `makeover2/` … `makeover6/` | Makeovers II–VI: plan, ledger, report, shots (makeover6: Held/Zero removal, Browser nav, QRose QR, bug hunt; delivered 0.8.0). |
| `astra/` | the external model programme (0.9.0): `LEDGER.md`, `fragments/` (astra-brief, batch reviews, integration, mascot-audit/fix, wc-removal-map/done), `incoming/` (the external model's 22 polished screen files as received), `shots/` (mascot contact sheet, Play icon). |
| `restore/` | the build machine restore ledger + final report (historical; current machine the build machine, restore records in `~/workspace/the build machine-restore-2026-12-17/`). |
| `research-*/`, `design-sources/`, `pipeline-raw/` | Research corpora (Play wave images, top wallets, UI waves, GPT-6.2-Sol corpus = reference only; an external model exception — §7). |
| `hidden_files/` | Internal bookkeeping not shown to the user. |

## 3. App module (`app/`)

| Path | What it is |
|---|---|
| `app/build.gradle.kts` | App build: Compose, ABI splits, signing (pinned keystore), lint config. |
| `app/libs/` | `wallet-core-4.8.4.aar` + `wallet-core-proto-4.8.4.jar` (WalletCore, not on Maven), `PROVENANCE.md` (SHA-256 pins), `ICON-PROVENANCE.md`, `FONT-PROVENANCE.md`. |
| `app/schemas/` | Exported Room schemas (pinned; migrations tested). |
| `app/lint-baseline.xml`, `app/proguard-rules.pro` | Lint baseline, shrinker rules. |
| `app/src/main/` | Production code + resources. |
| `app/src/test/` | JVM unit tests (mirror package layout + `wave2g/`). No WalletCore JNI here. |
| `app/src/androidTest/` | Instrumented tests (engine, ui, nonevm, data). Run per class via `am instrument`. |
| `app/src/debug/` | Debug-only sources. |
| `app/src/main/res/` | values (+ `values-es` Spanish), mipmaps (drawn-wallet launcher (ICON-QR): mint ground, safe-zone adaptive foregrounds, legacy square/round regenerated), drawable (incl. `ic_launcher_monochrome.xml` themed icon, `ic_notification_wallet.xml` silhouette, `wallet_splash.webp`; owl + widget assets deleted), font, xml, raw. Themes System/Light/Dark/Night (true black). |
| `app/src/main/assets/licences/` | Bundled licence texts shown in-app. |

## 4. Package map (`app/src/main/java/com/bawa/wallet/`)

> **Stale-map banner (2026-12-25 reverification):** the body below is
> programme history; package/file counts in it are stale. Current
> Kotlin file counts: `ui` 153 (incl. 49 files in `ui/screens/`),
> `swap` 24, `market` 19, `nonevm` 39, `nft` 7, `net` 6, `history` 18,
> `data` 16, `dapp` 8. No `values-es` (English-only resources).
> Licence audit: 40 declared dependencies mapped (not transitive
> closure). NFT readable 18/29 built-ins. Browser: Discover catalogue DApp links and NFT marketplace buy pages get a token-bound EIP-1193 provider bridge, and the provider follows https navigation within that visit. A repeat connect to an origin with a persisted per-origin permission is silent; sign/transaction approval is required every time. Arbitrary typed addresses, Learn and explorer pages are view-only with no bridge.
> Keyless: no embedded API keys; public endpoints only, with two named exceptions: OpenSea reads use a per-device minted instant key (minted on the device, not embedded), and one Alchemy public endpoint (World Chain) is used keylessly. Certificate pins enforced for two hosts
> (`mainnet.base.org`, `arb1.arbitrum.io`; leaf + intermediate, review by
> 25 Mar 2027, fail-open after); every other host is unpinned.

Root files: `MainActivity.kt` (entry), `WalletApplication.kt`,
`SettingsPrefs.kt`, `SafePrefs.kt`, `ShortcutTargetPolicy.kt`.

| Package | Files | Responsibility |
|---|---:|---|
| `ui/` | 140 | Everything visual + policy. Screens in `ui/screens/` (47 files: Portfolio, Send, Receive, Swap, Onboarding, Unlock, Settings, More, About, Defense, HouseKit, `Widgets.kt` = frozen-Defense wrappers, NOT a widget feature — home-screen widget removed RETEST10H; WalletConnect screen deleted 14 Dec 2026), tokens in `ui/theme/Theme.kt` (only raw hex), icons in `ui/icons/AppIcons.kt` (Heroicons). Rest is mostly `*Policy.kt` — pure, unit-tested decision logic (nav, home, copy-lint, motion, haptics, crash hardening) kept out of composables. `AppRoot.kt` wires navigation; `HouseQr.kt` is the QR composable. |
| `vault/` | 6 | `Vault.kt`, `VaultCrypto.kt`, `AndroidKeystoreProvider.kt`, `AutoLock.kt`, `EncryptedBackup.kt`, `WalletSecrets.kt`. Keystore AES-GCM + Argon2id/PBKDF2, biometric binding, lock-destroys-keys. |
| `engine/` | 5 | `KeyEngine.kt` (WalletCore bridge), `SeedMaterial.kt` (passphrase type-enforcement), `Bech32.kt`, xpub derivation/import. |
| `chains/` | 11 | Chain definitions/directory, custom chains, `ImportedChainData.kt` (MIT data), `RpcClient.kt` + overrides, ABI/ERC20/EIP-55/Hex. |
| `nonevm/` | 37 | Per-chain services: BTC/UTXO, Solana (incl. `SplTokens.kt` — SPL add-by-mint: exact-case mint validation, Token/Token-2022 mint-account parse, custom holdings merge), Cosmos (+staking), TON (+Jettons), Tron, Sui, Aptos, XRP, NEAR, Stellar, Algorand, Polkadot, Cardano; signer + history. |
| `send/` | 26 | Send pipeline: `SendService`, `TxBuilder`, `Signer`, `FeeOracle`, `SafetyGates`, `RiskLadder`, simulation (`SimulationChanges`, `EthSimulate`), name services (ENS/SNS/SPACE ID), poisoning/phishing screens, batch send. (Offline signing + paper sweep removed with the extras, 0.10.0.) `TxFinality.kt` is FROZEN. |
| `swap/` | 15 | `SwapService`, LI.FI + Kyber + Jupiter clients, net-of-gas ranking, route selection, spender/slippage/impact policies. |
| `history/` | 17 | History service/feed, RPC-log fallback (bounded, labelled), lifecycle spine, CSV export, `ZeroValue.kt` (canonical zero rule). |
| `data/` | 15 | Room `AppDatabase` + migrations, stores (balance, portfolio, price, token, contact, history, accounting), refresh worker, settle observer. |
| `tokens/` | 4 | Registry (hash-pinned), repository, metadata, bundled token icons (trustwallet/assets). |
| `prices/` + `market/` + `fx/` | 4+12+1 | Price service (DexScreener), charts/sparklines, token security, fiat FX. `market/` incl. `LiveChartPolicy.kt` (45s live refresh, keep-last-good, stale badge) + `TinyPricePolicy.kt` (sub-$0.01 unit prices at 4 sig figs) + Solana stats/chart legs in `MarketService.kt`. |
| `approvals/` | 1 | `ApprovalsService` — chain-wide Approval/ApprovalForAll scan + revoke. |
| `discover/` | 4 | `DiscoverCatalog.kt` (27 DApps, own-host icons `DappIcons.kt`), `LearnFeed.kt`/`LearnArticles.kt` (live Learn + search). Links open in `ui/screens/InAppBrowser.kt` https-only WebView. |
| `qr/` | 7 | QR encode/style/raster (QRose + ZXing), payment links/URIs, scan routing, `PlainDecimal` plain-amount gate. |
| `nft/` + `positions/` | 5+6 | NFT service/snapshots/hide rules; DeFi positions service/codec/snapshots. |
| `accounting/` | 5 | Journal events, FIFO cost basis, backfill. |
| `net/` | 4 | `HouseHttp`, `MarketHttp`, cert pins (+ `CERT-PINNING.md`), privacy splitting. |
| `alerts/` | 0 | Empty directory (price alerts removed with extras 15 Dec 2026); no code — do not resurrect. Tx-settle notifications live in `data/SettleObserver.kt`. |

Conventions visible in the tree: policy objects are pure and
unit-tested; screens compose policies + HouseKit components; money
figures in Inter tnum (`asFigures`; JetBrains Mono only for
addresses/hashes); strings externalised progressively
(EN/ES parity maintained); every programme leaves a ledger.

## 5. How to build, test, capture (VM)

Work on the VM (the build machine since 17 Dec 2026; verify the live machine name before use — the build machine stopped). Toolchain: JDK 17, Gradle wrapper 8.11.1, SDK android-36,
Android SDK android-35, emulator AVD `wallet-test` (Android 15,
1080×2400), anvil forks, Solana validator when needed.

```bash
# The gate — no delivery without it (stages 0–5, fail-fast)
scripts/verify.sh

# Unit tests (state expected tally first; tally fresh XMLs)
./gradlew :app:testDebugUnitTest

# Instrumented, per class (NEVER connectedDebugAndroidTest —
# it uninstalls the app and deletes in-test captures)
adb install -r app/build/outputs/apk/debug/app-arm64-v8a-debug.apk
adb shell am instrument -w -e class <fqcn> \
  com.bawa.wallet.test/androidx.test.runner.AndroidJUnitRunner
```

Captures: FLAG_SECURE makes screencap black — capture in-test via
`captureToImage()`, pull immediately. Install proofs 3/3 (fresh /
upgrade no-uninstall vault-intact / uninstall+reinstall) + logcat
FATAL/ANR check + ClamAV on every delivery. Full discipline:
skill §4.

## 6. Records discipline

No git repo — ledgers are the checkpoint trail. Every programme:
plan before code, ledger updated item-by-item with timestamps,
before/after captures, one consolidated report, APK archived by
hash. Branch records in `branches/` indexed by `POINTERS.md`.
Frozen four hash-pinned in `apps/android/scripts/verify.sh` stage 0 — touching
one is a STOP. Backup: complete hash-verified workspace snapshot on
the VM after every major programme; local tree is source of truth.

## 7. the external model polish, WalletConnect removal, mascot (0.9.0, 14 Dec 2026 — history)

**the external model:** an external model via the external-model route on the build machine (machine stopped
16 Dec 2026; current machine the build machine — route historical) polished 22 screen
files in 5 batches (Portfolio/Home, More, Discover/Browser,
HouseKit, Send, Receive, Swap, SwapPickerSheet, AmountKeypad,
Onboarding, Unlock, Settings, Activity, Collectibles, Positions,
Approvals, GlobalSearch, Scan, Accounts, Contacts, Alerts,
Widgets). Route: `claude -p --model gpt-6.3-astra` on the VM
(opencode route unreliable — timeout/empty). the external model got all VM
repos/skills access + the skill as brief
(`astra/fragments/astra-brief.md`); coordinator reviewed every
diff, applied review fixes, builds/captures/judges. This supersedes
the old "Muse builds UI, not GPT" rule for the external model only; GPT-6.2-Sol
stays reference-only. Ledger: `astra/LEDGER.md`.

**WalletConnect: removed from the app** at Bawa's direction —
29 files deleted (`wc/` package, WalletConnect screen,
`WcSimulationPolicy`, their tests, scripts/wc-dapp-peer.mjs (historical, not in tree)),
98 files edited, deps (`com.walletconnect` 1.35.2 `android-core` +
`web3wallet`) dropped from catalogue + build. Browser = link-only
directory (`discover/`); Scan refuses `wc:`/`WC:` by name; stored
projectId migrates out (`WalletSecrets.CONSUMED_API_KEYS =
emptySet()`, `apiKeys` parser kept). No projectId is owed; it is
not a blocker. **Optional re-add only if Bawa directs it:**
restore the 1.35.2 deps, user-supplied projectId in vault
`apiKeys` (`walletconnect_project_id`, re-added to
`CONSUMED_API_KEYS`, never embedded), `wc/` package around
`WcManager` + WalletConnect screen (proposal/tx/sign/typed-data
review, digest + raw hex, per-app accounts, EIP-5792 sendCalls,
EIP-7702 guard-only, chain-switch), Browser connect-capable again
(connected-sites/setup entrances), Scan `wc:` routing to pairing —
and prove it with a live relay round-trip on the owner's own
projectId before claiming it works. Full map:
`astra/fragments/wc-removal-map.md` + `wc-removal-done.md`;
skill §3 carries the recipe.

**Mascot (history):** drawn wallet icon (owl superseded/deleted — never resurrect), safe-zone adaptive
foregrounds, monochrome themed icon, notification silhouette,
legacy icons regenerated, dead glossy assets deleted
(`astra/fragments/mascot-fix.md`). DEEP TEST 0.10.1: splash art
inset 16% (`res/drawable/wallet_splash_inset.xml`) and launcher
foregrounds inset 7% in all six `mipmap-anydpi-v26/ic_launcher*.xml`
so system circle/safe-zone masks stop cropping the wallet.

## 8. History 0.9.5 → 0.10.1 (15–16 Dec 2026; superseded by §9, §10 + header)

- **0.9.5/code17 recheck2** (`recheck2/REPORT.md`, unit 2,688):
  swap quote reachable over-balance; unified multichain rows
  highest-first; in-app browser; honest forgot-password; password
  switch in More; one coin list; nav icons shape-stable; live
  Learn+search; DApp icons 27/27.
- **0.9.6/code18 launch-blockers** (`launch/REPORT.md`, unit 2,695):
  error-UX law (allowlist + CleanErrors, no raw errors openly);
  NFT Blockscout-first → OpenSea per-device instant key for
  Base/Arbitrum/Polygon/BNB (owner decision pending); gas tracker
  cached/<60s/3s deadline; MON/HYPE/FTM/OKB priced; B19+monkey pass.
- **0.9.7/code19 ICON-QR** (`icon-qr/REPORT.md`, unit 2,696):
  drawn wallet icon replaces owl everywhere; animated QR logo
  composited exact-centre (never library withLogo), decode-proven;
  System/Light/Dark/Night themes; unified Receive all chains.
- **0.9.8/code20 FINAL** (`final/REPORT.md`): QR centre icons
  bigger (decode re-proven), targetSdk 36, zero-trust check.
- **0.9.9/code21 skill-test fixes; 0.10.0/code22 phone-verdict**
  (`skill-test/REPORT.md`, unit 2,594): additional features removed
  entirely (Token safety, Converter, alerts, gas tracker, watchlist,
  offline signing, paper sweep, Widget section), Receive `copyPublic`
  fix, density raise. Phone verdict: **no crash, UI nice** — the
  crash chapter closed by observation, never by claim.
- **0.10.1/code23 DEEP TEST** (`deeptest/LEDGER.md` +
  `deeptest/fragments/`): SPL add-by-mint (AddToken "Solana" chain,
  mint preview, added-tokens remove list; sentinel chainId −2);
  live chart on EVM + SPL detail (45s, keep-last-good) + tiny-price
  formatting; About in More (`ui/screens/About.kt`,
  `ui/AboutPolicy.kt`); browser view-only connect dialog
  ("Can't connect here"), back-history, Retry, SSL-cancel; splash
  16% + launcher 7% insets; tap-to-copy recovery phrase (owner
  override; `copySensitive` only, 30s auto-clear, warning on
  screen); NFT OpenSea-first routing + honest truncation; import
  normalisation (12/15/18/21/24 words, numbered pastes); custom
  chain hex IDs. Named remains (still open 17 Dec): ZEC
  receive-only, BTC broadcast unproven, OpenSea instant-key
  Bawa decision, EIP-1193 vs view-only Bawa decision,
  release signing owner-held, independent audit outstanding.
  Privacy/terms drafts: `launch/PRIVACY-DRAFT.md`,
  `launch/TERMS-DRAFT.md` (drafts, not legal advice).

## 9. RETEST10H (16 Dec 2026, floor 23:45 IST; baseline 0.10.5/code27)

Records: `retest10h/PLAN.md`, `LEDGER.md`, `BUG-REGISTER.md`,
`CORRECTION-PLAN.md`, `findings/` (visual 40: 9H/25M/6L; static
35: 3H/17M/15L; ccxt, exchange-tier, nft-marketplaces, repos,
static-gates). No early delivery; phone verdict still owed.

- **NFT route** (`nft/NftService.kt`): incremental per-chain
  publishing (onPage/onChain, 25s/chain, no all-or-nothing);
  `routeFor` matrix — Blockscout where proven, OpenSea primary
  Base/Arbitrum/Polygon/BNB + fallback elsewhere (13 slugs,
  **13/13 live-probed 200 on 17 Dec 2026** incl. `bsc`,
  `NFT-EXCHANGE-PROOF-RESULTS.md` §3; 400 = unavailable;
  Robinhood/Stable/Arc unverified-disabled, no guessed slug),
  Routescan keyless ownership last (Eth/Avalanche/Mantle, 2rps).
  Readable 17/29 built-ins. Gallery 17 Dec: first paint ≤~3 s,
  settle ~28 s, 2,072+ collectibles, partial publish proven
  (`NFT-TOUR-RESULTS.md`). OpenSea instant-key manager:
  single-flight mint, `key|mintedAtMs` store, ~6d re-mint, rotate
  once 401/403, <=2 concurrent, 429 backoff. Gallery: one unified
  grid, search name/contract, chain badge, honest unavailable.
- **Exchange chart tier** (`market/ExchangeChartPolicy` +
  MarketService): CCXT library rejected (no Kotlin/Android, Java
  21+ virtual threads vs minSdk26/JVM17); native Binance primary /
  Coinbase secondary public OHLCV for allowlisted majors keyed by
  (chainId, contract/native), parallel with stats, +/-10% sanity,
  fallback Binance->Coinbase->GT->CoinGecko->checkpoints.
  Sequential 1,038ms vs single-call 571ms local medians; GT
  ~10-30/min vs Binance ~3,000/min. FTM frozen leg removed.
  Memecoins/customs: DEX only, no exchange request.
- **About/Manage anatomy:** About plain icon+bold title+muted
  subtitle, no disc/card/dividers/chevrons, package row shown,
  rows app/package/custody/Security & Privacy Policy/License
  only. Manage wallet: search pill, Total assets (partial
  labelled, watch excluded), group header+total+chevron,
  Account 01/02 rows, check selected only, Add wallet pinned;
  search "account 1" exact (never Account 10).
- **Density/IA:** SizeTokens button 50/row 56/disc 40/action 48,
  SegmentPillHeight 36 inside 48 touch row, ContentMaxWidth 640;
  Dark indigo vs Night black; Inter tnum money. IA dedup:
  Settings-hub duplicates + More Browser/gear removed, one home
  per destination (tests route via More/nav-browser).
- **Removed/dead:** home-screen widget entirely (provider/policy/
  toggle/cache/resources/tests -> absence pins); dead chains
  LEGACY history-only, never ALL/BUILT_INS.
- **Deps/gates:** Bouncy Castle 1.79->**1.85** (5 OSV CVEs, 1.81
  insufficient); **VIBRATE** permission added (haptics were dead);
  lint baseline 145->**82** (real errors fixed, stale pruned with
  proof, never regenerated; 17 Dec the build machine lint 0 errors /
  147 issues, unit 2,830 — see header); detekt config `formatting:` block
  removed (detekt-cli 1.23.8 could not parse it — had never run;
  290 weighted issues main); spotless config-only (stacked-KDoc
  parse abort, rule not weakened).
- **Data recipients (new/expanded):** Coinbase public market data
  (chart tier; token/pair + IP, no addresses), Binance chart use,
  Routescan keyless (IP + address, Eth/Avalanche/Mantle NFT
  fallback), OpenSea expanded slug set (IP + address, per-device
  instant key). In-app list: `ui/DataRecipientsPolicy.kt`
  (Price and market sources; Collectible indexer) — keep app =
  privacy policy = data-safety in sync on any host change.

## 10. Continuation / thorough batches 1–10 (17 Dec 2026, 0.10.7/code29 → 0.10.16/code38)

Records: `continuation/THOROUGH-PLAN.md` (P1–P7 stopped-prompt
reconciliation, 10h floor 17 Dec 14:21 IST → 18 Dec 00:21 IST),
`continuation/LEDGER.md`, `continuation/REPORT.md`,
`continuation/findings/` (audits, `batch8-crash-more.txt`,
`batch9-data.md`, `batch9-captures.md`, Maestro yamls),
`continuation/shots/`, `continuation/batch*-manifest.sha256`.
Each batch: expected unit tally stated in the ledger before the
run and hit exactly (2,861 → 2,982), verify GATE PASSED, install
upgrade Success, FATAL 0. Interim APKs; final delivery after the
floor + phone verdict.

- **Batches 1–7:** visual VA fixes, data-route DR fixes
  (Routescan cursor/partial-keep, weighted NFT leg budgets
  Blockscout 3 : OpenSea 2 : Routescan 1, named unchecked
  chains), SA-01 i18n slices (parity 381 → 1008), SA-06
  force-unwraps to zero code `!!` in main, SA-03 OpenSea key
  Keystore-wrapped, B7-01 decimals-poison bound 0..36 at
  ingestion/legacy-read/format sink, fault fixes (non-positive
  price never overrides good, CleanErrors cause-chain/404/IPv6).
- **Batch 8 / 0.10.14/code36 — More crash + lockout + HTTP caps:**
  HIGH deterministic More-tab crash (FlowRow intrinsic query ×
  BoxWithConstraints-rooted `HouseQuickAction`) fixed with plain
  weighted `Row` (VA-17 3-across / 2+1 kept); regression unit
  pin + `MoreNavRegressionTest` + Maestro all-nav. Pre-existing
  androidTest compile break fixed (`performLongClick` →
  `performTouchInput { longClick() }`) — it is how the crash
  shipped untested. B7-02: `ui/UnlockLockoutPolicy.kt` monotonic
  `elapsedRealtime` + wall-clock reboot fallback, capped 30s,
  security writes `commit()`. B7-03: `net/HouseHttp.kt`
  `writeTimeout` + `callTimeout = connect + 2×read` on every
  house client; `cappedBodyText` at every house call site
  (SMALL 2 MiB / STANDARD 8 MiB / LARGE 16 MiB). B7-05/06
  ScamGate/WatchOnly i18n + button height; parity 1155/1155.
- **Batch 9 / 0.10.15/code37 — fake-token ranking + dust price:**
  B9D-01 HIGH fake PEPE (claimed $782M liquidity, $0.16 volume)
  ranked #1 on liquidity alone → `searchRankScore`
  (`market/MarketService.kt`) caps liquidity by 20× volume and
  $100k/trade, unknown volume 1%, age <1h tenth / <24h quarter /
  unknown half; applied to backing-pair, order and pair image;
  demoted, not hidden. B9D-02 dust pools ($2.22/$0) outvoted the
  real $3,841 pool → `prices/PairPriceSanity.kt` depth-weighted
  median, vote `log10(1+liquidity)` above floor lesser of $100
  and 1% of deepest, plain-median fallback at zero depth;
  raw-liquidity weighting rejected (claimed-$100k wild pool).
  B9D-03 negative fiat sign; NFT Back-to-More
  (`NavPolicy.nftBackReturnsToMore`) + filtered header count;
  captures 35 PNG (Night, NFT Search+badge, About/Manage
  anatomy); parity **1318/1318**.
- **Batch 10 / 0.10.16/code38 — parity 1408 + detekt triage:**
  SA-01 LearnLiveUi/AddToken/ReplacementReview/Contacts,
  parity **1408/1408**; detekt generic catches narrowed
  13 sites (132 → 119) where callee failure type is known,
  plain outcomes unchanged, remaining 119 intentional
  boundaries (`continuation/findings/batch10-workerB-detekt.md`);
  B7-07 pinned done; skill 1,762 lines, copies identical.
- **Deferred honestly:** SA-01
  remainder surfaces, DR-08 venue cooldown/parallel, final
  visual pass + P2/P5/P6 final-build re-drive, Settings-hub
  Back. Skill §10 carries the reusable lessons.


## 11. Mega 18h programme (19–20 Dec 2026, in progress)

Owner restructure 14:06 IST 19 Dec: 3h understand/install/
manual check + 3h cause/fix-finding + 12h fixing visual
UI/UX = 18h from 12:27 IST 19 Dec, floor ends 06:27 IST
20 Dec. Checklist/phase map: `connect3h/MEGA-PLAN.md`;
ledger: `connect3h/LEDGER.md`; findings: `connect3h/findings/`
(connect.md, connect-safety-audit.md, visual.md). Baseline
0.10.36/code58, unit 3,215. English only (supersedes §9/§10
i18n parity as current spec; parity text is history).

- **EIP-1193 connect (landed P1):** `dapp/` package
  (DappCore, Eip712, DappSigning, ProviderScript, DappSession,
  DappSheets, DappHost) + `InAppBrowser.kt` token-bound bridge
  (128-bit per-document token in injected closure, native
  origin binding, rotation on navigation, invalidated on lock)
  + `Discover.kt` enableProvider=true (Learn/explorer/token
  pages stay view-only) + AppRoot VM CompositionLocal and
  browser-storage clear on every LOCKED transition. Signing
  reuses currentSigner/requireStepUp/SendService; watch
  refused 4100; eth_sign 4200; per-origin persisted permission
  + revoke. Live-proven Uniswap/Aerodrome (test mnemonic,
  nothing broadcast): `connect3h/shots/connect-*.png`.
  Deviations: add-chain unknown 4902, watchAsset 4200,
  built-in switch targets only, frozen Defense no dApp row.
  WalletConnect still absent (optional skill recipe only).
  Supersedes "browser view-only / EIP-1193 open decision" in
  header/§1/§7 — those are history.
- **Visual codification (landed P1 batches):** RadiusTokens
  Chip10/Control16/Card20/Panel28/Sheet28, HouseMenuDisc,
  HouseBigTitleHeader, heroFigureStyle, houseSheetPadding/
  HouseSheetTitle, Market groups, skeleton geometry, visible
  overflow/⋮ affordances. Evidence: findings/visual.md,
  shots/c3h-*.png (Nord/360/600/landscape/320dp/font scales).
- **Finer-details rule:** app shows only important details;
  finer details live in this guide + skill catalogue (skill
  mega section) for skill-created apps. Safety disclosures
  move to chips/one-tap sheets, never deleted.
- **Round-2 batches (19 Dec afternoon, findings in
  connect3h/findings/{token-chart,nft-marketplace,
  cross-swap-learn,visual}.md; recipes in skill mega
  section):**
  - Unified token/chart/pump: one anatomy order all
    families, `UnifiedChartSection` on unified page,
    `TokenChartAnatomy` shared SPL/native, VM snapshot
    cache + early exchange publish + reserved skeletons
    (split-second), dashed bridges across every gap +
    span fix (CELO dots), `YoungTokenChartPolicy` finer
    GT granularity + `PumpCurvePolicy` bonding progress.
    Targeted unit VM-green; integrated full unit
    3283/3283 + lint 15:22 IST 19 Dec (findings/
    integration.md), captures judged (CELO dashed
    bridges, sparse skeleton).
  - NFT marketplace: `nft/NftMarketplace.kt` +
    `ui/screens/NftMarketplace.kt`, empty-gallery listed
    section (OpenSea per-device key EVM connectable buy
    via in-app EIP-1193; Magic Eden Solana + Getgems/TON
    Center keyless display+redirect View-not-Buy; Rarible/
    HOT Craft redirects; Reservoir/Paras/Mintbase dead
    recorded). Integrated 15:10 IST: captures 6/6,
    live total=12 {MAGIC_EDEN=8, GETGEMS=4},
    failed=[OPENSEA] per-device mint rate-limit
    fail-soft; TON 429 pacing+retry fix. Quarantined
    tarball never used; fresh archive hash-verified.
  - Cross-swap autoroutes: CrossSwap model/net ranking +
    Relay/gas.zip/STON.fi quote clients, comparison-only
    line, execution deliberately gated (destination
    review/status/spender admission/payload builder owed).
    Learn 6→11 sources + dedupe/cap/search ranking. Send
    fee pinned below keypad + cancellation race fixed.
    Integrated: CrossSwap+Learn live pass, full unit
    3283/3283, DappConnectLiveTest OK (Uniswap/
    Aerodrome). Execution of autoroutes still gated.
- **Wave2 deepening (15:25 IST 19 Dec, findings in
  connect3h/wave2/findings/wave2.md):** manual every-
  section emulator tour (hierarchy; screencap is
  FLAG_SECURE blank, captures via captureToImage).
  Finer-details audit: token Market surface = cap/FDV/
  liquidity/volume24/change24/range; ratios, pool
  composition, sub-day windows, trades, pool age behind
  Details expander (same values, none deleted; pin
  Wave2FinerDetailsTest + w2-market captures). Defect:
  Search Popular-failed block headlined over family
  Your-tokens rows (familyHits omitted from silent
  condition) — fixed + pin. VM proof 15:46 IST:
  compile PASS, Wave2 2/2, captures 3/3 judged,
  DU2/NFT-market/token-chart captures OK; full unit
  regression running at writing, ledger is truth.
- **Wave2 execution audit (findings/wave2-execution.md):**
  Relay/gas.zip/STON.fi remain comparison-only with exact
  blockers (Relay v2 sunset 23 Feb 2027 + payload discarded
  + nested-approve same-chain; gas.zip no minimum; STON.fi
  no local payload builder/router allowlist/decode-back).
  LI.FI cross named closest-safe; OpenSea buy executable
  via connect with listing-binding/chain-seeding/Seaport
  gaps named. No code changed in that audit.
- **Wave3 LI.FI cross execution (findings/wave3.md):**
  `swap/CrossExecution.kt` user-request-bound validation
  (never quote-vs-itself), recipient=owner bound three ways
  (request = action.toAddress = BridgeData receiver),
  strict DiamondCalldata decode, admitted tools only
  (across/near/eco/stargateV2/polymerStandard, selectors
  pinned; opaque tools comparison/refused by name),
  destination review + tracked-record v2 + 240×15s poll +
  two-leg result (origin receipt ≠ received). Cross
  calldata check not toggleable. Proof: targeted 25/25,
  regression 98/98, compile/assemble PASS; live cross test
  paced after LI.FI 429, nothing broadcast.
- **Wave3 Seaport + marketplace binding:** `dapp/Seaport.kt`
  fulfill basic (00000000)/order/advanced decode,
  SimulationChanges "+1 NFT" line, expected-listing
  MATCH/MISMATCH/UNVERIFIABLE line in dApp sheet (non-MATCH
  ack-required, renders before prep failure), chain seeding
  MarketBrowse.seedChainId (connect sheet names/binds it,
  never silent), houseSheetPadding in DappSheets. Batch/
  conduit = UNVERIFIABLE never MATCH. OpenSea live
  review/reject drive specified, still not run.
- **Wave3/4 visual finer details:** NFT price pill never
  ellipsises (step-down/wrap, font>1.6 under subtitle),
  2-line tile title reserve, marketplace-only subtitle,
  detail dedupe (provenance contract/token/seller), Send
  fee tiers "~figure" via FeeOracle.quotes() (cached/fresh/
  labels-only on failure); Wave3CaptureTest 11/11 judged.
  Wave4 batch A (Accounts reserved check slot, Learn
  Updated wraps + thumb column, Receive chevron house
  glyph, Discover host bodyMedium, Settings name wraps)
  — VM proof round 5: pins in 3,343/3,343, captures 8/8
  in wave9-live 45/45 judged (Learn ellipsis remains).
- **Integration2 (findings/integration2.md):** full unit
  3,308/6-fail triage fixed (orphan collectibles strings
  deleted EN+ES 1584/parity 1608, copy-lint LI.FI
  brand-dot neutralised + self-test, cd-null/OSV audited)
  and VM-proven round 5 (below): 3,343/3,343 + lint +
  verify.sh GATE PASSED. Quarantined tarball never used.
- **Skill conversion (round 3, 16:07 IST 19 Dec):** backend
  ours (invariant: EIP-1193 bridge/gates, LI.FI cross
  validation/decode/tracked v2, Seaport binding,
  marketplace hardening/Buy-vs-View, finer safety floor),
  frontend theirs (templates T1–T6 re-skin sheet/tile/row
  anatomy only; hiding a host/minimum/binding line/fee
  figure is a gate weakening, not a variant). Skill mega
  section 2,395→2,577 lines, copies identical
  (custom-skills = .agents, sha256 a6a84de2…). Re-count/
  re-hash at final delivery after floor 06:27 IST 20 Dec.
- **Wave5 tour handoff (findings/wave5.md):** seeded noob
  tour written (`connect3h/wave5/drive-tour.py`, seed
  20261219: DOGE/ETH/POL/CELO/BONK, amounts
  0.0001/0.037/0.001, clear-field unlock, stop-before-
  confirm/buy) but NOT run — VM saturated (load 118,
  exec timeouts), queue yielded to wave6-live to avoid
  duplicate drives. Local audit of unclaimed files
  (AmountEntryPolicy, chart a11y, ellipsis sites) found
  no defect; that is audit evidence, not tour proof.
- **Wave6 visual (findings/wave6-visual.md):** 13 finer
  defects fixed locally across 14 files (Licences pill
  wrap, Xpub house rows, address-sheet QR token size,
  replacement-fee hero ladder, batch-leg weighted
  columns, scam-bullet fontScale offset, step-up/
  allowlist/simulation species, grouped gas figure,
  AddToken SPL floor/hairlines, keypad backspace glyph,
  stale owl comments) + Wave6VisualTest 8 pins +
  Wave6CaptureTest 13 captures. No new strings,
  homepage/frozen untouched. VM proof round 5: pins in
  3,343/3,343, captures 13/13 in 45/45 judged
  (Licences/swipe breaks remain, wave10).
- **Wave6 live (findings/wave6-live.md):** LI.FI cross
  paced live quotes, quote-only, test owner, nothing
  signed/broadcast: polymerStandard Base USDC 10 →
  Arbitrum USDC mirror validation 16/16 PASS; across
  Base ETH 0.01 → Arbitrum native txValue exact
  fromAmount 7/7 PASS; quotes saved
  `connect3h/wave6/lifi-quote-*.json`. App-code
  CrossExecutionLiveTest PASS round 5
  (wave9-live); OpenSea review/reject + tour remainder
  still OWED (below).
  eco/stargateV2/near live matrix still sparse.
- **Wave7 visual (findings/wave7-visual.md):** 9 finer-
  defect groups fixed locally across 9 files (NoteRow
  safety-note strength, pull-disc species, swipe label
  start-only reserve, poisoning expander/heading,
  swap-picker columns/mono/Unverified pill/55% list cap,
  NonEvm disc/jetton/signature, Solana SPL/liquid/stake
  species + visible truncation, approvals tabular figure,
  contact merged TalkBack node) + Wave7VisualTest 9 pins
  + Wave7CaptureTest 12 captures. Defense.kt
  frozen-four: audit/capture only, not edited. VM proof
  round 5: pins in 3,343/3,343, captures 12/12 in 45/45
  judged (picker/swipe truncation remains, wave10).
- **Integration3 (findings/integration3.md):** local
  static green (frozen four = verify.sh pins, no Upstream
  endpoint, strings 1584/1584 + plurals 24/24, cd-null
  78 = audited budget, Kotlin 1118 files, unit @Test
  annotations 3325 — not a tally); chevron-grey census
  fixed in code (Learn thumb ink → onSurface, OSV
  189/769). Fresh sync archive 5.3 MB/1362 entries
  sha256 9f5a5fea… ready, alternate route, quarantined
  tarball never used. One sequential VM run queued
  (compile → targeted pins → LI.FI live → full unit →
  lint → verify.sh → assemble/install → wave4/6
  captures → DappConnectLive → OpenSea reject/no-buy →
  FATAL) behind sibling saturation; 300s probe timed
  out 16:31 IST. Superseded round 5: integration2 +
  wave9 landed that proof (below), via fresh hash-
  verified archives, quarantined tarball still unused.
- **Skill conversion (round 4, 16:32 IST 19 Dec):** wave4–7
  + integration2/3 converted into skill mega section
  (finer catalogue wave5/6/7 + census discipline, LI.FI
  live mirror proof with app-code leg still owed, OpenSea
  drive still not run, owed-proof register with exact
  quiet-window order). Skill 2,578→2,721 lines, copies
  identical (custom-skills = .agents, sha256
  b91e41b1…). Version unbumped 0.10.36/code58; floor
  06:27 IST 20 Dec, no early final. Re-count/re-hash at
  final delivery.

- **Wave8 visual (findings/wave8-visual.md):** 8 finer
  groups (About icon title-line alignment, More quick-
  action 0.88 measurer safety + password-error live
  region, WatchOnly tint as card fill, skeleton
  fractional bars/dividers-between, font-scaled field
  slot + house disabled ink, HouseQr fills box, segmented
  selected-on-screen, Scan one-padding/frame guard) +
  Wave8VisualTest 9 pins + Wave8CaptureTest 12 captures.
  No new strings, homepage/frozen untouched. VM proof
  round 5: pins in 3,343/3,343, captures 12/12 in 45/45
  judged (About package break remains, wave10).
- **Wave9 visual Positions (findings/wave9-visual.md):**
  6 groups (trust lines bodyMedium/full ink, CouldntCheck
  gap/top, Collateral/Selected HouseStatusPill, Cosmos
  dividers-between/tabular/claim-align, validator visible
  truncation) + Wave9VisualTest 7 pins + Wave9CaptureTest
  6 captures written. Proof: sync 53f135e9… hash-verified,
  compile main+androidTest OK, Wave9VisualTest 7/7 VM.
  OWED then: 6 PNG pull+judge + recount. Round-6
  supersede: captures 6/6 judged wave11, pins inside
  3,364/3,364 (not the 3,343).
- **Wave9 live (findings/wave9-live.md):** CrossExecution
  LiveTest PASS app-code 16:54 IST (polymerStandard
  to=min=9975000, recipient test owner, eta 1080,
  quote-only). Captures 45/45 OK (Wave4 8/Wave6 13/
  Wave7 12/Wave8 12), pulled hash-verified dbaf87c0…,
  contact sheets judged in `connect3h/wave9-live/shots/`;
  7 finer defects named (Learn ellipsis, JetBrains break,
  swipe truncations ×2, frozen Defense breaks, picker
  long name, About package break) — wave10 fixed,
  wave11 capture-proved (round 6 below); frozen
  Defense breaks audit-only. Emulator lessons:
  universal APK on x86_64 (arm64 split = instr crash),
  copy APKs outside build outputs, -gpu off (swiftshader
  segfaults), gradlew --stop around transform cleanup.
  DappConnect part6 connect legs failed on persisted
  per-origin permission/reused vault (test not idempotent,
  not app defect); clean rerun PASSED part7 pm-clear
  fresh, 1 test 9/9 legs (ledger 17:34 IST; integration2
  17:32 rerun collided with wave9 tour2, nothing signed).
  OpenSea review leg PASS wave11 to Bawa wallet
  Installed wallet list; native-sheet reject OWED,
  no buy (round 6 below).
- **Integration2 proof (round 5):** full unit
  3,343/3,343 + lintDebug PASS (archive e3720fa4… hash-
  verified; 3,308/6 all fixed, +35 wave4/6/7/8 tests);
  verify.sh GATE PASSED (frozen four, secret scan clean
  23,045 files after 4 adjudicated allowlist entries,
  unit/lint/assemble, arm64 7e7fb7ef… 57,503,449B cert
  pinned, zipalign); NftMarketplaceCaptureTest 6/6 +
  G16SwapFormTest 7/7 FATAL 0. Version unbumped
  0.10.36/code58, floor 06:27 IST 20 Dec, no early final.
- **Skill conversion (round 5, 17:33 IST 19 Dec):**
  wave8/wave9/integration2 converted (finer catalogue
  wave8/wave9-Positions/wave9-live judging + census
  proof, proof marks superseded honestly: 3,343/3,343 +
  verify PASS, captures 45/45, CrossExecutionLive +
  DappConnect clean rerun PASS; owed OpenSea drive +
  wave9 captures/recount). Skill 2,721→2,852 lines,
  copies identical (custom-skills = .agents, sha256
  13b64c6f…). Re-count/re-hash at final delivery.

- **Wave10 visual (findings/wave10-visual.md):** wave9-
  live 7 finer defects + address orphan + xpub ragged
  fixed (swipe verb wraps, picker figure amount-only
  step-down, grouped address, stacked xpub, About/
  Licences/Learn font-scaled steps; Learn font2 ellipsis
  VA-26 accepted). Wave10VisualTest 7 pins +
  Wave10CaptureTest 12 captures; sync 9/9 hash-verified,
  compile OK, 7/7, regression 8 classes green. No new
  strings, homepage/frozen untouched.
- **Wave11 visual+live (findings/wave11.md, close
  19:07 IST):** 7 finer fixes (value-pair stack, picker
  symbol/figure, batch amount stack, Licences stack,
  swipe 3-line) pins 7; compile+lint EXIT0, full unit
  3,364/3,364 failures=0, assemble+universal install
  Success, captures Wave9 6+Wave10 12+Wave11 8=26/26
  judged (`connect3h/wave11/shots{,2}/`); tour remainder
  PASS Send-fee/Swap-live-quote x3/More/About/Manage/
  pump-chart. OpenSea review PASS to Bawa wallet
  Installed (EIP-6963 live); native-sheet reject OWED
  (WebView row zero a11y bounds, FLAG_SECURE black
  screencap, scans closed modal; DappConnect 9/9 proves
  native sheets), NO buy/sign/broadcast.
- **Wave11 audit (findings/wave11-audit.md, local):**
  zero-trust recheck — frozen=verify pins, no Upstream/WC
  dependency, EN/ES 1584/1584. W11-1 Discover false
  "can't connect" copy fixed, W11-2 ES view-only x4
  fixed, W11-3 stale owl comments, W11-4 MEGA-PLAN
  12[x]/21[~]/2[ ]. W11-1..3 compile/unit proof owed
  next quiet sync, NOT in 3,364; verify.sh rerun on
  final tree owed. Cross autoroutes NOT met
  (comparison-only).
- **Skill conversion (round 6, 19:08 IST 19 Dec):**
  wave10/wave11/wave11-audit converted (finer catalogue
  wave10/wave11 + audit, EIP-1193/NFT OpenSea marks
  narrowed honestly, round-6 proof+owed register:
  3,364/3,364, captures 26/26, tour PASS; owed OpenSea
  native reject + W11 proof + final re-drive/matrix +
  phone verdict). Skill 2,852→2,967 lines, copies
  identical (custom-skills = .agents, sha256
  7c056d34…). Version unbumped 0.10.36/code58; floor
  06:27 IST 20 Dec, no early final. Re-count/re-hash
  at final delivery.
- **Wave12 visual (findings/wave12-visual.md, close
  19:30 IST):** 10 finer-defect groups from wave11
  shots2 leftovers + finer audit (batch header stack +
  fee NBSP/full-ink + totals HouseInfoRow reflow, picker
  long-symbol figure stack + labelMedium step-down
  font>1.15, xpub subtitleMono break-after-ellipsis,
  Activity identity/note 2-line + disclosure ink x3,
  Collectibles detail collection 2-line + owner ink,
  GlobalSearch partial ink, Discover host/summary ink)
  pins Wave12VisualTest 5 (+ stale Wave7 pin updated);
  sync 11/11 hash-verified, compile+lint EXIT0, full
  unit 3,369/3,369 failures=0, assemble+universal
  install Success, captures Wave12 9/9 x3 rounds pulled
  (893ff11e…/ae08129f…/c97771d1…) judged
  (`connect3h/wave12/shots{,2,3}/`), FATAL 0. Wave11
  picker Nord last-letter break fixed; approvals chip-
  edge clip accepted scroll affordance. No new strings,
  homepage/frozen untouched, version unbumped
  0.10.36/code58. W11-1..3 NOT in 3,369 (files not in
  wave12 sync), proof still owed; verify.sh final-tree
  rerun + OpenSea native reject still owed.
- **Skill conversion (round 7, 19:33 IST 19 Dec):**
  wave12 converted (mega intro round-7, finer catalogue
  wave12, round-7 proof+owed register: 3,369/3,369,
  captures 9/9 x3 judged; owed OpenSea native reject +
  W11 proof + verify.sh final tree + final re-drive/
  matrix + phone verdict, none closed by prose). Skill
  2,967→3,057 lines, copies identical (custom-skills =
  .agents, sha256 9132ad86…). Version unbumped
  0.10.36/code58; floor 06:27 IST 20 Dec, no early
  final. Re-count/re-hash at final delivery.
- **Wave13 visual (findings/wave13-visual.md, close
  19:53 IST):** 10 finer-defect groups from finer audit
  (candle extreme-price BigDecimal normalisation +
  volume, gap-chart marker inset, chain-dir provenance/
  empty/more full ink, AddressBlock 48dp floor,
  simulation tabular figures + gap, result hero
  step-down + confirmations/destination/stepper full
  ink + facts HouseInfoRow reflow/NBSP + measured-width
  stepper share, contacts scope/showing/fiat/chain full
  ink, NFT partial/venue-2-line/connect-note full ink)
  pins Wave13VisualTest 5; sync 11/11 hash-verified,
  compile+lint EXIT0, full unit 3,374/3,374 failures=0
  x3 rounds, assemble+universal install Success
  (360e8d64…), captures Wave13 9/9 x5 rounds pulled
  (7a36625f…/9f4c8d71…/d5feece2…/b04a58f4…/dca1afe5…)
  judged (`connect3h/wave13/shots{,2,3,4,5}/`), FATAL 0.
  Stepper mid-word breaks took batches 2-5 to close.
  No new strings, homepage/frozen untouched, version
  unbumped 0.10.36/code58. W11-1..3 NOT in 3,374 (files
  not in wave13 sync), proof still owed; verify.sh
  final-tree rerun + OpenSea native reject still owed;
  leftovers sim long-symbol + HouseRow title breaks
  320dp/font2.0 named for next wave.
- **Skill conversion (round 8, 19:56 IST 19 Dec):**
  wave13 converted (mega intro round-8, finer catalogue
  wave13, round-8 proof+owed register: 3,374/3,374 x3,
  captures 9/9 x5 judged; owed OpenSea native reject +
  W11 proof + verify.sh final tree + final re-drive/
  matrix + phone verdict, none closed by prose). Skill
  3,057→3,154 lines, copies identical (custom-skills =
  .agents, sha256 20d731bb…). Version unbumped
  0.10.36/code58; floor 06:27 IST 20 Dec, no early
  final. Re-count/re-hash at final delivery.

- **Wave14 visual (findings/wave14-visual.md, close
  20:32 IST 19 Dec):** 9 finer-defect groups (HouseRow
  value stacks at font>1.15 + selector subtitle/
  HouseFittedToken measured-fit symbol + strip facts
  bodyMedium, simulation figure/symbol split+fitted
  whole, Accounts honesty/watch full ink, Swap balance/
  fiat/approx/route figures + shortfall/no-price/hint/
  cross/defense bodyMedium + freshness labelLarge ink,
  About subtitle/icon ink, Learn provenance/updated/
  reader ink, Receive identity/account/path ink, Settings
  safety-toggle/impact/trust/conversion/backup bodyMedium
  ink, AddToken/Licences/Onboarding seed-chips/NonEvm
  freshness/AmountKeypad no-price full ink) pins
  Wave14VisualTest 5 (+3 old pin files updated); sync
  15/15 hash-verified, lint BUILD SUCCESSFUL x3,
  assemble+universal install Success (63f135cf…),
  captures Wave14 9/9 x6 rounds pulled+judged
  (`connect3h/wave14/shots{,2,3,4,5,6}/`, shots6 contact
  final), symbol whole every geometry. Unit proof HONEST:
  tally 3,379, 4 old pins updated, full rerun 1 live
  SwapFork fork-revert failure, single rerun PASS — clean
  full-suite 3,379/3,379 failures=0 rerun still OWED, not
  claimed. FATAL only round1 licence-fixture nested-
  scroll crash (fixture fixed, app unaffected). No new
  strings, homepage/frozen untouched, version unbumped
  0.10.36/code58. W11-1..3 NOT in 3,379 (files not in
  wave14 sync), proof still owed; verify.sh final-tree
  rerun + OpenSea native reject still owed; leftovers
  Learn headline + HouseRow title 2-line ellipsis
  320dp/font2.0 named.
- **Skill conversion (round 9, 19 Dec evening):**
  wave14 converted (mega intro round-9, finer catalogue
  wave14, round-9 proof+owed register: tally 3,379 with
  live-fork flake + single rerun PASS, clean full-suite
  rerun owed, captures 9/9 x6 judged; owed OpenSea native
  reject + W11 proof + verify.sh final tree + final
  re-drive/matrix + phone verdict, none closed by
  prose). Skill 3,154→3,269 lines, copies identical
  (custom-skills = .agents, sha256 9e6bd6ca…). Version
  unbumped 0.10.36/code58; floor 06:27 IST 20 Dec, no
  early final. Re-count/re-hash at final delivery.
- **Wave15 visual (findings/wave15-visual.md, close
  20:45 IST 19 Dec):** 7 finer-defect groups (Activity
  bounds/fiat/stuck/replacement + capture-found replaced-
  pill stack at font>1.15, GlobalSearch scope/trust/
  subtitle/#id, Collectibles scope/partial/collection,
  NonEvmHistory limits/errors, Positions stamp/ask/
  empty, SwapPicker identity + HouseFittedToken fitted
  symbol, SolanaExtras/StepUp/Send-defense/Batch-fee/
  Replacement-hash/AmountKeypad secondary+unit — all
  bodyMedium full ink) pins Wave15VisualTest 5 (+Wave9
  pin bodySmall 3->0 updated); sync 14/14 hash-verified
  (compile caught AmountKeypad comment swallowing a
  brace, fixed + resync hash-equal), lint BUILD
  SUCCESSFUL x2, assemble+universal install Success x2
  (b86d3c39…, ca2e1fee…), captures Wave15 9/9 x2 rounds
  pulled (d30b976d…, d07044d6…) judged
  (`connect3h/wave15/shots{,2}/`, shots2 contact final),
  title/chain/button + symbol whole every geometry.
  Unit proof HONEST: tally 3,384 hit, full run 2 fails
  (TokenRegistryLive RPC flake + Wave9 pin), rerun both
  + Wave15 PASS — clean full-suite 3,384/3,384
  failures=0 rerun still OWED, not claimed (supersedes
  owed clean 3,379 rerun). FATAL only old wave14
  licence-fixture crash 14:45 UTC. No new strings,
  homepage/frozen untouched, version unbumped
  0.10.36/code58. W11-1..3 NOT in 3,384 (files not in
  wave15 sync), proof still owed; verify.sh final-tree
  rerun + OpenSea native reject still owed; leftovers
  MoneyFigure extreme unit break + picker search
  placeholder ellipsis + chain chips scroll-cut
  320dp/font2.0 named.
- **Skill conversion (round 10, 19 Dec evening):**
  wave15 converted (mega intro round-10, finer catalogue
  wave15, round-10 proof+owed register: tally 3,384 hit
  with TokenRegistryLive flake + Wave9 pin, rerun PASS,
  clean full-suite rerun owed, captures 9/9 x2 judged;
  owed OpenSea native reject + W11 proof + verify.sh
  final tree + final re-drive/matrix + phone verdict,
  none closed by prose). Skill 3,269→3,390 lines, copies
  identical (custom-skills = .agents, sha256 05ccf55a…).
  Version unbumped 0.10.36/code58; floor 06:27 IST
  20 Dec, no early final. Re-count/re-hash at final
  delivery.

- **Wave16 visual (findings/wave16-visual.md, close
  21:08 IST 19 Dec):** 7 finer-defect groups closing the
  wave15 leftovers first (MoneyFigure ladder + stacked
  HouseFittedToken fitted unit whole -- capture-found
  batch2 VERYLONGMEMEC/OIN break at 320dp/font2.0
  closed; SwapPickerSheet chain chips FlowRow wrap, no
  scroll-cut, + search placeholder step-down/whole-word
  2-line wrap at font>1.3 closing the placeholder
  ellipsis; Accounts balance/watch-message + HouseKit
  selector title body strength; Swap relay figure,
  NonEvm symbol, Discover learn meta, Positions
  withheld Total full ink; Licences detail + Result
  stepper label body strength) pins Wave16VisualTest 5;
  sync 12/12 hash-verified (compile caught FlowRow
  experimental opt-in, fixed + resync hash-equal),
  lint EXIT0 x2, assemble+universal install Success x2
  (d39d1a14..., a1cfbe67...), captures Wave16 9/9 x2
  rounds pulled+judged (`connect3h/wave16/shots{,2}/
  contact-wave16.png`), unit/placeholder whole, chips
  all visible every geometry. Unit proof CLEAN:
  3,389/3,389 failures=0 errors=0 skipped=0 batch1 AND
  final-tree rerun -- round-10 owed clean 3,384 rerun
  paid/superseded, not carried forward; batch2 between
  carried 1 live SwapForkLiveTest fork flake (no swap
  logic touched), named not hidden. FATAL only old
  wave14 licence-fixture crash 14:45 UTC. No new
  strings, homepage/frozen untouched, version unbumped
  0.10.36/code58. W11-1..3 NOT in 3,389 (files not in
  wave16 sync), proof still owed; verify.sh final-tree
  rerun + OpenSea native reject still owed; leftovers
  picker chips tall one-per-row stack 320dp/font2.0
  (all visible whole) + wave14 Learn/HouseRow ellipsis
  named.
- **Skill conversion (round 11, 19 Dec evening):**
  wave16 converted (mega intro round-11, finer catalogue
  wave16, round-11 proof+owed register: CLEAN
  3,389/3,389 x2 with batch2 SwapFork flake named,
  captures 9/9 x2 judged; owed OpenSea native reject +
  W11 proof + verify.sh final tree + final
  re-drive/matrix + phone verdict, none closed by
  prose). Skill 3,390->3,509 lines, copies identical
  (custom-skills = .agents, sha256 f8a3b33b...).
  Version unbumped 0.10.36/code58; floor 06:27 IST
  20 Dec, no early final. Re-count/re-hash at final
  delivery.


- **Wave17 visual (findings/wave17-visual.md, close
  21:22 IST 19 Dec):** 4 finer-defect groups (HouseRow
  identity subtitles subtitleStrong opt-in -- bodyMedium
  full ink, never ellipsised -- at 13 non-home callers
  Contacts/GlobalSearch x6/NonEvmHistory/Send/Settings
  x3/Solana validator, HouseRow default + WatchBadge
  unchanged so homepage untouched; capture-found batch1
  VERYLONGMEMECOIN strong subtitle broke mid-token
  320dp/font2.0, HouseKit fitted-token branch
  subtitleStrong+word>12 fitted it whole batch2;
  Collectibles/GlobalSearch NFT #id bodyMedium, Video/
  chain/Swap-Best badges labelLarge; InAppBrowser HTTPS
  shield full ink IconGlyph; Widgets FromToArrow + Swap
  expired-quote dash full ink) pins Wave17VisualTest 3
  (+ContinuationBatch4/Makeover4 pins updated); sync
  17/17 + 6/6 hash-verified, lint EXIT0 x2, assemble+
  universal install Success x2 rounds (6ec00f53...),
  captures Wave17 9/9 x2 rounds pulled+judged
  (`connect3h/wave17/shots2/contact-wave17.png`), fitted
  token whole, subtitles wrap whole words full ink.
  Unit proof CLEAN, honestly: batch1 3,392 with 2 pin
  fails (video-badge regex distance, chevron-grey count
  1->0 after shield ink; pins updated), batch2 full
  rerun CLEAN 3,392/3,392 failures=0 errors=0 skipped=0
  -- clean proof landed, not owed, claim rests on
  batch2. FATAL 0. No new strings, homepage/frozen
  untouched, version unbumped 0.10.36/code58. W11-1..3
  NOT in 3,392, proof still owed; verify.sh final-tree
  rerun + OpenSea native reject still owed; leftovers
  Defense frozen grey-small (audit-only), WatchBadge
  labelSmall (home-shared), picker/NFT-price step-downs
  fit-proven, picker chips tall stack + wave14 Learn/
  HouseRow ellipsis named.
- **Skill conversion (round 12, 19 Dec evening):**
  wave17 converted (mega intro round-12, finer catalogue
  wave17, round-12 proof+owed register: CLEAN
  3,392/3,392 batch2 with batch1 2 pin fails named,
  captures 9/9 x2 judged; owed OpenSea native reject +
  W11 proof + verify.sh final tree + final
  re-drive/matrix + phone verdict, none closed by
  prose). Skill 3,509->3,640 lines, copies identical
  (custom-skills = .agents, sha256 e99cd652...).
  Version unbumped 0.10.36/code58; floor 06:27 IST
  20 Dec, no early final. Re-count/re-hash at final
  delivery.

- **Wave18 visual (findings/wave18-visual.md, close
  21:47 IST 19 Dec):** 5 finer-defect groups (grey-
  small census outside home/frozen near-exhausted;
  DappSheets granted-address/checking-status/
  revealed-calldata full ink, Accounts group/
  account/watch identity uncapped + watch address
  wrap, Licences title + Activity dust identity/
  user note uncapped, HouseFilterButton count
  labelMedium + pill min-size + label softWrap
  false, WatchBadge opt-in strong labelLarge
  Accounts-only/home default unchanged) pins
  Wave18VisualTest 5 (+Makeover4B4 pin updated);
  capture-found x3 rounds count-disc "99" clip ->
  pill, account-name cap cut -> uncapped, filter
  label mid-word break -> softWrap=false; sync
  11/11+6/6+2/2 hash-verified, compile/targeted
  EXIT0 x3, lint EXIT0 x3, assemble+universal
  install Success x3 rounds (62dd5d60...), captures
  Wave18 9/9 x3 rounds pulled+judged
  (`connect3h/wave18/shots3/contact-wave18.png`),
  FATAL 0. Unit proof NOT clean: tally 3,397 hit
  (3,392+5) but batch2+3 each 1 live
  TokenRegistryLive Polygon RPC HTTP 401 failure
  (live external) -- clean 3,397/3,397 rerun OWED,
  not claimed. No new strings, homepage/frozen/
  strings untouched (Portfolio 167c5ffe.../Defense
  3b95b4d3...), version unbumped 0.10.36/code58.
  W11-1..3 NOT in 3,397, proof still owed;
  verify.sh final-tree rerun + OpenSea native
  reject still owed; leftovers Defense frozen
  grey-small, WatchBadge home labelSmall, Learn/NFT
  2-line caps, picker/simulation fit step-downs,
  two-button fixture clip 320dp/font2.0, picker
  chips tall stack + wave14 Learn/HouseRow ellipsis.
- **Executable autoroutes B1-B3 local
  (findings/executable-autoroutes.md, 21:36-21:46
  IST 19 Dec, worker floor 03:36 IST 20 Dec):**
  Relay/gas.zip/STON.fi comparison-only blocker
  being removed via sealed legs, never flag flips.
  Live quote-only evidence (test address, nothing
  signed/broadcast): Relay orderData binding +
  depositNative/depository + status v3 waiting
  non-terminal + v2 sunset/v3-keyed failure-
  isolation; gas.zip strict deposit decode +
  evidenced origins + short ids + estimate-no-
  minimum ack gate + $0.25-$50; STON.fi simulate/
  v1-v2 payload/pTON/jetton evidence + customPayload
  trap recorded. B1-B3 landed LOCALLY (Relay sealed
  cross + gas.zip sealed estimate + CrossSwapQuotes
  concurrent LI.FI+Relay+gas.zip net-ranked
  failover + Swap route list + tracked v3 status/
  Activity/result) -- VM compile/unit/fork/capture
  proof OWED (yielded to wave18), B4 STON.fi, B5
  Jupiter swipe, B6 proof matrix open. Not
  executable-proven; homepage/frozen untouched,
  version unbumped.
- **Skill conversion (round 13, 19 Dec evening):**
  wave18 + autoroutes B1-B3 converted (mega intro
  round-13, finer catalogue wave18, autoroutes
  recipe round-13 update, round-13 proof+owed
  register: tally 3,397 NOT clean Polygon RPC 401
  x2 clean rerun owed, captures 9/9 x3 judged;
  autoroutes local-only VM/B4-B6 owed; owed OpenSea
  native reject + W11 proof + verify.sh final tree
  + final re-drive/matrix + phone verdict, none
  closed by prose). Skill 3,640->3,881 lines,
  copies identical (custom-skills = .agents,
  sha256 03d19be9...). Version
  unbumped 0.10.36/code58; floor 06:27 IST 20 Dec,
  no early final. Re-count/re-hash at final
  delivery.

- **Executable autoroutes proof part1 + interim
  release (findings/executable-autoroutes.md,
  B4-B5 local 21:49 / proof 22:12 / interim
  release 22:16 IST 19 Dec, worker floor 03:36
  IST 20 Dec):** B4 STON.fi TON swap sheet +
  B5 Jupiter swipe landed; VM compile EXIT0,
  targeted 37/37, live autoroute 7/7 quote/
  build-only, lint EXIT0, assemble universal
  af729990... install Success, AutoroutesCapture
  7/7, captures 6/6 x2 judged, FATAL 0, frozen
  four byte-identical, Portfolio 167c5ffe...
  unchanged, verify.sh stage0 PASS (secret scan
  only pre-existing Wave15 fixtures, not full
  gate). Per-provider exact: LI.FI same+cross
  executable (cross net $15.523 findings,
  validated); Kyber same-chain best executable;
  Jupiter Solana quote+build + swipe, no
  broadcast; Relay cross executable sealed
  (net $15.607, USDC exact approve+top-up,
  executor re-bind tamper PASS, fork receipt
  0x8fafd279... status non-terminal fork-only)
  but Relay same-chain stays comparison (nested
  approvals) and v2 sunset/failure-isolation
  stands; gas.zip cross native Best executable
  estimate net $15.617/~$15.61 (strict decode,
  evidenced origins only, $0.25-$50, estimate
  ack, NO minimum, fork receipt 0xdfb355ab...
  status NOT_FOUND fork-only, outbound proof
  before received); STON.fi v1 native + v2.2
  jetton executable plans body-verified vs
  tonapi ask wallet, sign-test decode-back NO
  broadcast (broadcast unproven). Ranking
  concurrent LI.FI+Relay+gas.zip net-of-gas
  failure-isolated, tamper drops to comparison.
  Full unit NOT clean: 3,418 tally 1 fail
  TokenRegistryLive Polygon RPC HTTP 401 live
  external -- clean 3,418/3,418 rerun OWED,
  autoroutes reclaim VM after wave19 for final
  clean rerun/assemble/captures before 03:36
  IST floor. No real funds, version unbumped.
- **Wave19 visual local + VM claim (findings/
  wave19-visual.md, start 21:50 / local 21:54 /
  VM claim 22:17 IST 19 Dec):** 7 finer groups
  in 8 screen files (HouseCompactSegment +
  Settings impact pills heightIn grow not clip
  font2.0, Collectibles detail/hidden/tile
  identity, Accounts ENS/watch uncapped, NonEvm
  hero fitted symbol, Learn header stamp squeeze
  + Search verb whole, GlobalSearch title
  uncapped, NftMarketplace price pill uncapped)
  pins Wave19VisualTest 5 (+2 old height->
  heightIn) + Wave19CaptureTest 9 written; no
  new strings, homepage/frozen hashes unchanged,
  autoroutes files untouched. VM proof IN
  PROGRESS claimed 22:17 IST after autoroutes
  interim release, NOT done: sync/compile/
  targeted/full-unit clean rerun/lint/assemble/
  install/captures 9 pull+judge owed, siblings
  yield until WAVE19_DONE.
- **Skill conversion (round 14, 19 Dec late
  evening):** autoroutes proof part1/interim +
  wave19 local/VM-claim converted (mega intro
  round-14, finer catalogue wave19, autoroutes
  recipe round-14 per-provider update, round-14
  proof+owed register: live 7/7, fork receipts,
  STON sign-test no broadcast, tally 3,418 NOT
  clean Polygon 401 clean rerun owed, wave19 VM
  in progress not done; owed OpenSea native
  reject + W11 proof + verify.sh final tree +
  final re-drive/matrix + phone verdict, none
  closed by prose). Skill 3,881->4,196 lines,
  copies identical (custom-skills = .agents,
  sha256 f65365a9...). Guide 1,067->1,145
  lines, TIMELINE 466->503 lines.
  Version unbumped 0.10.36/code58; floors
  autoroutes 03:36 IST + mega 06:27 IST 20 Dec,
  no early final. Re-count/re-hash at final.

- **Wave19 visual CLOSE (findings/wave19-visual.md,
  ledger 22:24 part1 / 22:37 CLOSE IST 19 Dec,
  ~10.17h/18h):** supersedes round-14 local/
  in-progress mark. 7 finer groups + 3 capture-
  found groups (segment/impact pills grow
  heightIn + HouseFittedToken segment labels,
  Collectibles hidden/tile/detail identity,
  Accounts ENS/watch uncapped, NonEvm hero
  fitted/stacked symbol stack threshold 1.15,
  Learn header stacked stamp + Search whole,
  GlobalSearch title + NftMarketplace price pill
  uncapped) pins Wave19VisualTest 5 (+5 old pins
  updated); compile/targeted/lint EXIT0,
  assemble/universal install Success x3 rounds
  (7ec109e8...), captures Wave19 9/9 x3 rounds
  pulled+judged connect3h/wave19/shots{,2,3}/
  contact-wave19.png, FATAL 0. Full unit 3,424
  tally NOT clean at close (1 TokenRegistryLive
  Polygon RPC HTTP 401 live external, clean
  rerun owed autoroutes final). Homepage/frozen/
  strings untouched, no new strings, WAVE19_DONE.
- **Executable autoroutes proof part2 (findings/
  executable-autoroutes.md, ledger 22:38 reclaim
  / 22:45 proof part2 IST 19 Dec, worker floor
  03:36 IST 20 Dec):** CLEAN full unit
  3,424/3,424 failures=0 errors=0 skipped=0,
  lint EXIT0, assemble universal f44e10d8...
  install Success, AutoroutesCaptureTest 7/7,
  captures 6/6, FATAL 0, findings B1-B6 checked,
  tracked STON.fi loader/status poll + executor
  re-bind tamper PASS. Pays round-14 owed clean
  rerun + wave19-close owed clean 3,424.
  Per-provider scope as round-14 (LI.FI cross /
  Kyber same / Jupiter / Relay cross / gas.zip
  estimate-no-minimum / STON.fi plans+sign-test
  executable-proven as scoped; Relay same-chain
  comparison honest; STON.fi broadcast unproven;
  no real-funds broadcast). Interim VM release
  22:45 IST, deepening/audit to 03:36 IST floor,
  no early final. Clean 3,424 superseded as
  current claim by wave20 tally below.
- **Wave20 visual CLOSE (findings/wave20-visual.md,
  ledger 22:44 start+local / 22:52 VM claim /
  23:08 CLOSE IST 19 Dec, ~10.68h/18h):** 5 finer
  identity/money 2-line-cap groups, 34 sites in
  14 screen files (HouseRow identity titles
  uncapped at 17 non-home callers GlobalSearch/
  Contacts/Receive/More/Onboarding/Settings/
  ChainDirectoryPicker/Send/XpubAddresses,
  NonEvm token + Settings hub names uncapped,
  marketplace tile/detail prices uncapped,
  HouseKit selector + StripCell label/value
  uncapped, Send/Result/Replacement/NonEvm money
  heroes uncapped) + 2 capture-found groups
  (strip step-down + StripRow stack full-width
  font>1.15, Send heroFigureStyle step-down);
  pins Wave20VisualTest 5 (+Makeover3D7 pin
  updated); compile/targeted/lint EXIT0 x3,
  assemble/universal install Success x3 rounds
  (71da45df...), captures Wave20 9/9 x3 rounds
  pulled+judged connect3h/wave20/shots{,2,3}/,
  FATAL 0. Full unit 3,429 tally NOT clean
  (batch1 TokenRegistryLive + fork live +
  Makeover3D7 pin; batch2+3 1 fail
  ExecutableAutoroutesForkLive gas.zip fork live
  external) -- clean 3,429/3,429 rerun OWED
  autoroutes final reclaim before 03:36 IST
  floor. Homepage/frozen/strings untouched
  (Portfolio 167c5ffe..., Defense 3b95b4d3...,
  HouseRow home default titleMaxLines=2 kept),
  no new strings, WAVE20_DONE, VM released to
  autoroutes.
- **Skill conversion (round 15, 19 Dec late
  evening):** wave19 CLOSE + autoroutes proof
  part2 CLEAN 3,424/3,424 + wave20 CLOSE tally
  3,429 NOT clean converted in sequence (mega
  intro round-15, finer catalogue wave19 CLOSE
  proof + wave20, autoroutes recipe round-15
  sequence update, round-15 proof+owed register;
  clean 3,424 superseded history not current,
  clean 3,429 rerun owed autoroutes final;
  owed OpenSea native reject + W11 proof +
  verify.sh final tree + final re-drive/matrix +
  phone verdict, none closed by prose). Skill
  4,196->4,513 lines, copies identical
  (custom-skills = .agents, sha256 21d25a97...).
  Guide 1,145->1,236 lines, TIMELINE 503->538
  lines. Version unbumped 0.10.36/code58; floors
  autoroutes 03:36 IST + mega 06:27 IST 20 Dec,
  no early final. Re-count/re-hash at final.

- **Executable autoroutes impact fix + 3,429
  rerun (findings/executable-autoroutes.md,
  ledger 23:13 reclaim / 23:16 interim release
  IST 19 Dec, worker floor 03:36 IST 20 Dec):**
  Relay top-up impact fix synced (extraReceived
  counted in price impact -- extra received on
  top of quoted output must enter the impact
  figure, never sit outside it). Full-unit rerun
  tally 3,429 NOT clean: 2 fails, both LI.FI
  HTTP 429 live throttle (SwapForkLive +
  SwapQuoteLive), lint EXIT0. Round-15 owed
  clean 3,429 NOT paid by this run; 429 is live
  provider throttling, not a route regression.
  VM released interim to wave21 23:16 IST;
  autoroutes reclaims later for final paced
  clean rerun before 03:36 IST floor, no early
  final. Per-provider scope as round-14/15
  (Relay same-chain comparison honest, STON.fi
  broadcast unproven, no real-funds broadcast).
- **Wave21 visual CLOSE (findings/wave21-visual.md,
  ledger 23:07 start / 23:12 local / 23:17 VM
  claim / 23:32 CLOSE IST 19 Dec, ~10.92h/18h):**
  7 finer shared-component-cap / small-grey-
  identity groups in 13 screen files (HouseRow
  mono subtitle + GlobalSearch subtitle uncapped,
  HouseSelectChip wrapLabel opt-in enabled
  Approvals/Learn/Discover/NftMarketplace with
  default unchanged for yielded callers,
  status-pill wrap AddToken/Accounts/Onboarding,
  Positions/Settings identity headings
  titleMedium, Receive network-chip full ink,
  Collectibles detail fallback uncapped) +
  1 capture-found (long asset symbol mid-token
  break -> HouseFittedToken in Positions); pins
  Wave21VisualTest 5 (+ContinuationBatch3
  subtitle-cap pins updated); compile/targeted/
  lint EXIT0 x2, assemble/universal install
  Success x2 rounds (2c72539b...), captures
  Wave21 9/9 x2 rounds pulled+judged
  connect3h/wave21/shots{,2}/, FATAL 0. Full
  unit 3,434 tally NOT clean (batch1 2 stale
  ContinuationBatch3 pins updated; batch2 2 live
  external TokenRegistryLive + SwapForkLive) --
  clean 3,434/3,434 rerun OWED autoroutes final
  reclaim before 03:36 IST floor; clean 3,424
  and all 3,429 runs superseded history, never
  current claim. Homepage/frozen/strings
  untouched (Portfolio 167c5ffe..., Defense
  3b95b4d3..., HouseRow home default
  titleMaxLines=2 kept), no new strings,
  WAVE21_DONE, VM released to autoroutes.
- **Skill conversion (round 16, 19 Dec late
  evening):** autoroutes impact fix + 3,429
  tally 2x LI.FI HTTP 429 + wave21 CLOSE tally
  3,434 NOT clean converted in sequence (mega
  intro round-16, finer catalogue wave21,
  autoroutes recipe round-16 impact rule +
  sequence update, round-16 proof+owed register;
  clean 3,434 rerun owed autoroutes final,
  superseding clean-3,429 debt by moved tally
  not by payment; owed OpenSea native reject +
  W11 proof + verify.sh final tree + final
  re-drive/matrix + phone verdict, none closed
  by prose). Skill 4,513->4,764 lines, copies
  identical (custom-skills = .agents, sha256
  805be349...). Guide and TIMELINE counts in
  ledger round-16 entry. Version unbumped
  0.10.36/code58; floors autoroutes 03:36 IST +
  mega 06:27 IST 20 Dec, no early final.
  Re-count/re-hash at final.

- **Executable autoroutes 3,434 rerun
  (findings/executable-autoroutes.md, ledger
  23:34 reclaim / 23:37 interim release IST
  19 Dec, worker floor 03:36 IST 20 Dec):**
  autoroutes reclaimed VM after wave21 for its
  final full-unit rerun; tally 3,434 NOT clean,
  1 fail TokenRegistryLive Polygon RPC HTTP 401
  live external, lint EXIT0. Round-16 owed clean
  rerun NOT paid by this run; a registry 401 is
  a live external leg, not a route regression.
  VM released interim to wave22 23:37 IST;
  autoroutes continues audit/deepening to
  03:36 IST floor, reclaim for final, no early
  final. Per-provider scope as round-14/15/16
  (Relay same-chain comparison honest, STON.fi
  broadcast unproven, no real-funds broadcast).
- **Wave22 visual CLOSE (findings/wave22-visual.md,
  ledger 23:32 start / 23:33 local / 23:37 VM
  claim / 23:45 resume / 23:52 CLOSE IST 19 Dec,
  ~11.25h/18h):** 6 finer library-default
  small/grey + last-line-cap groups in 7 files
  (HouseField supporting slot bodyMedium/full ink
  + reserved line -- descriptions carry fee/
  balance facts, errors safety verdicts;
  HouseSearchField placeholder uncapped;
  SwipeToConfirm money label uncapped; Receive
  group heading HouseSectionLabel; Learn/Discover
  provenance bodyMedium; Onboarding progress/
  stage bodyMedium); pins Wave22VisualTest 5
  (+Wave8/Wave10/Wave11 stale pins updated);
  sync 12/12 hash-verified, compile/targeted
  Wave22+21/lint/assemble/install Success x2 all
  EXIT0, universal 4bdfaf14..., captures Wave22
  9/9 pulled+judged connect3h/wave22/shots/
  contact-wave22.png, no capture-found fix,
  FATAL 0. Full unit CLEAN 3,439/3,439
  failures=0 errors=0 skipped=0 (expect 3,439
  stated first) -- owed clean rerun PAID at the
  moved tally on the integrated tree; clean
  3,424 and all 3,429/3,434 runs superseded
  history, never current claim. Paying the debt
  does not close autoroutes: final reclaim/audit
  before 03:36 IST floor still owed, any code
  changed there reopens a clean rerun.
  Homepage/frozen/strings untouched (Portfolio
  167c5ffe..., Defense 3b95b4d3..., HouseRow home
  default titleMaxLines=2 kept), no new strings,
  WAVE22_DONE, VM released to autoroutes.
- **Skill conversion (round 17, 19 Dec late
  evening):** autoroutes 3,434 tally 1 Polygon
  401 + wave22 CLOSE CLEAN 3,439 converted in
  sequence (mega intro round-17, finer catalogue
  wave22, autoroutes recipe round-17 sequence
  update, round-17 proof+owed register; owed
  clean rerun paid by proof, autoroutes final
  leg + OpenSea native reject + W11 proof +
  verify.sh final tree + final re-drive/matrix +
  phone verdict still owed, none closed by
  prose). Skill 4,764->5,015 lines, copies
  identical (custom-skills = .agents, sha256
  a28b965e...). Guide and TIMELINE counts in
  ledger round-17 entry. Version unbumped
  0.10.36/code58; floors autoroutes 03:36 IST +
  mega 06:27 IST 20 Dec, no early final.
  Re-count/re-hash at final.

- **Autoroutes targeted rerun (findings/
  executable-autoroutes.md, ledger 23:55 reclaim
  / 23:56 interim release IST 19 Dec):**
  autoroutes reclaimed VM after wave22's release
  (clean 3,439 then current) for a targeted
  ExecutableAutoroutes* live rerun -- BUILD
  SUCCESSFUL on the integrated tree. Targeted
  proof only; no full-suite claim rides on it.
  VM released interim to wave23 23:56 IST;
  autoroutes continues audit/deepening to
  03:36 IST 20 Dec floor, reclaim for final, no
  early final. Per-provider scope as round-14/
  15/16/17 (Relay same-chain comparison honest,
  STON.fi broadcast unproven, no real-funds
  broadcast).
- **Wave23 visual CLOSE (findings/wave23-visual.md,
  ledger 23:54 start / ~23:57 local + VM claim /
  00:07 CLOSE IST 20 Dec, ~11.67h/18h):**
  6 finer labelLarge-identity/safety + unpinned-
  description-ink groups in 9 screen files (Send
  contact-chip name bodyMedium/full ink; Settings
  appearance/launcher choice labels bodyMedium;
  Onboarding view-only badge bodyMedium; Poisoning
  compare toggle bodyMedium + full-different
  explicit ink; Receive network-chip chain name
  bodyMedium; Contacts/Discover/Collectibles/
  NftMarketplace description explicit onSurface)
  + 1 capture-found (Settings choice labels
  System/Midnight mid-word break 320dp/font2.0 ->
  HouseFittedToken bodyMedium); pins
  Wave23VisualTest 5; sync 11/11 hash-verified x2,
  compile/targeted Wave23+22/lint/assemble/install
  Success x2 rounds all EXIT0, universal
  b280428f..., captures Wave23 9/9 x2 rounds
  pulled+judged connect3h/wave23/shots{,2}/
  contact-wave23.png, FATAL 0. Full unit 3,444
  tally NOT clean (batch1 2 live external
  TokenRegistryLive + SwapForkLive, batch2 1 live
  external SwapForkLive; expect 3,444 stated
  first) -- clean 3,444/3,444 rerun OWED
  autoroutes final before 03:36 IST floor; clean
  3,439 superseded history, never current claim,
  live-external fails are not visual/route
  regressions. Homepage/frozen/strings untouched
  (Portfolio 167c5ffe..., Defense 3b95b4d3...,
  HouseRow home default titleMaxLines=2 kept),
  no new strings, WAVE23_DONE, VM released to
  autoroutes.
- **Skill conversion (round 18, 19-20 Dec night):**
  autoroutes targeted rerun + wave23 CLOSE tally
  3,444 NOT clean converted in sequence (mega
  intro round-18, finer catalogue wave23,
  autoroutes recipe round-18 sequence update,
  round-18 proof+owed register; clean rerun owed
  autoroutes final, OpenSea native reject + W11
  proof + verify.sh final tree + final re-drive/
  matrix + phone verdict still owed, none closed
  by prose). Skill 5,015->5,273 lines, copies
  identical (custom-skills = .agents, sha256
  a3ffece7...). Guide and TIMELINE counts in
  ledger round-18 entry. Version unbumped
  0.10.36/code58; floors autoroutes 03:36 IST +
  mega 06:27 IST 20 Dec, no early final.
  Re-count/re-hash at final.

- **Autoroutes clean rerun / interim release
  (findings/executable-autoroutes.md, ledger
  00:13 reclaim / 00:18 interim release IST
  20 Dec):** autoroutes reclaimed VM after
  wave23's release (tally 3,444 NOT clean then
  current) for the owed clean full-unit rerun --
  CLEAN 3,444/3,444 failures=0 errors=0
  skipped=0, lint EXIT0. Round-18 clean-rerun
  debt paid by proof at the same tally; wave23's
  live-external SwapForkLive failure was external,
  never a visual/route regression. VM released
  interim to wave24 00:18 IST; autoroutes
  continues audit/deepening to 03:36 IST 20 Dec
  floor, no early final. Per-provider scope as
  round-14/15/16/17/18 (Relay same-chain
  comparison honest, STON.fi broadcast unproven,
  no real-funds broadcast).
- **Wave24 visual CLOSE (findings/wave24-visual.md,
  ledger 00:08 start / ~00:09 local / 00:18 VM
  claim / 00:35 CLOSE IST 20 Dec, ~11.85h/18h):**
  6 finer bare/inherited-text groups in 16 screen
  files (menu bare text bodyMedium/full ink
  Accounts/Collectibles/Send asset; snackbar
  strongMessage opt-in HouseKit + Collectibles
  caller, default unchanged for home/Activity;
  safety explicit ink AllowlistGate/
  PoisoningTakeover/ScamGate/SimulationCard;
  Send review facts ink; identity/money ink
  Approvals/BatchSend/Contacts/Licences/Xpub/
  Collectibles/AddressBlock; reader ink Discover/
  LearnLiveUi); pins Wave24VisualTest 5; sync
  18/18 hash-verified, compile/targeted
  Wave24+23/lint/assemble/install Success x2 all
  EXIT0, universal 9a8b50fb..., captures Wave24
  9/9 pulled+judged connect3h/wave24/shots/
  contact-wave24.png, FATAL 0. Full unit CLEAN
  3,449/3,449 failures=0 errors=0 skipped=0
  (expect 3,449 stated first) -- current claim;
  clean 3,444 and wave23's 3,444 tally superseded
  history, never current claim. Emulator disk
  FATAL at 547M free recovered by freeing
  regenerable app/build + gradle caches/8.11.1
  + daemon only (-> 2.5G free; modules-2, repos,
  backups untouched). Homepage/frozen/strings
  untouched (Portfolio 167c5ffe..., Defense
  3b95b4d3..., HouseRow home default
  titleMaxLines=2 kept), no new strings,
  WAVE24_DONE, VM released to autoroutes
  (00:36 IST reclaim, targeted rerun, floor
  03:36 IST; any autoroutes code change reopens
  a clean rerun).
- **Skill conversion (round 19, 20 Dec night):**
  autoroutes clean 3,444 interim release + wave24
  CLOSE CLEAN 3,449 + autoroutes 00:36 IST reclaim
  converted in sequence (mega intro round-19,
  finer catalogue wave24, autoroutes recipe
  round-19 sequence update, round-19 proof+owed
  register; clean-rerun debt paid, autoroutes leg
  to 03:36 IST floor + OpenSea native reject +
  W11-1..3 proof + verify.sh final tree + final
  re-drive/matrix + phone verdict still owed, none
  closed by prose). Skill 5,273->5,556 lines,
  copies identical (custom-skills = .agents,
  sha256 97d42b3d...). Guide and TIMELINE counts
  in ledger round-19 entry. Version unbumped
  0.10.36/code58; floors autoroutes 03:36 IST +
  mega 06:27 IST 20 Dec, no early final.
  Re-count/re-hash at final.

- **Autoroutes targeted rerun / interim release
  (findings/executable-autoroutes.md, ledger
  00:36 reclaim / 00:39 interim release IST
  20 Dec):** autoroutes reclaimed VM after
  wave24's release (CLEAN 3,449 then current)
  for a targeted ExecutableAutoroutes* rerun --
  BUILD SUCCESSFUL, targeted proof only, no
  full-suite claim, autoroutes not closed. VM
  released interim to wave25 00:39 IST;
  autoroutes continues audit/deepening to
  03:36 IST 20 Dec floor, reclaims after
  WAVE25_DONE, no early final. Per-provider
  scope as round-14/15/16/17/18/19 (Relay
  same-chain comparison honest, STON.fi
  broadcast unproven, no real-funds broadcast).
- **Wave25 visual CLOSE (findings/wave25-visual.md,
  ledger 00:37 start / 00:38 local / 00:40 VM
  claim / 00:52 CLOSE IST 20 Dec, ~12.05h/18h):**
  6 finer bare/inherited-text groups in 25 files
  (picker/chain menu bare text opt-in
  strongMenuOption bodyMedium/full ink HouseKit
  + AddToken/Contacts/BatchSend x2/Receive x3/
  Settings x3, default off so Activity caller
  unchanged, Onboarding chain candidate pinned
  direct; dialog safety ink AppRoot/
  ScreenshotDetection/Unlock/More/InAppBrowser/
  StepUp; Settings phrase-warning 4 safety lines
  + trust/completeness ink; bare errors
  bodyMedium Onboarding/ReplacementReview/Send
  x3/Settings x4/BatchSend/FieldComposition;
  settle verbs titleMedium AddressBlock/Receive;
  identity/money/trust/completeness explicit ink
  83 sites AddToken/Approvals/GlobalSearch/
  Licences/NftMarketplace/Receive/ScamGate/Scan/
  Unlock/Onboarding/Settings/Positions/Result/
  Replacement); pins Wave25VisualTest 5; sync
  27/27 hash-verified, compile/targeted
  Wave25+24/lint/assemble/install Success x2 all
  EXIT0, universal 38feec90..., captures Wave25
  9/9 pulled+judged connect3h/wave25/shots/
  contact-wave25.png, FATAL 0. Full unit CLEAN
  3,454/3,454 failures=0 errors=0 skipped=0
  (expect 3,454 stated first) -- current claim;
  clean 3,449 superseded history, never current
  claim. First compile failed settle-comment
  brace, fixed+resync. VM disk 813M free, freed
  regenerable wave25-apks/staging only.
  Homepage/frozen/strings untouched (Portfolio
  167c5ffe..., Defense 3b95b4d3..., HouseRow home
  default titleMaxLines=2 kept), no new strings,
  WAVE25_DONE, VM released to autoroutes (floor
  03:36 IST; any autoroutes code change reopens
  a clean rerun).
- **Skill conversion (round 20, 20 Dec night):**
  autoroutes targeted interim release + wave25
  CLOSE CLEAN 3,454 converted in sequence (mega
  intro round-20, finer catalogue wave25,
  autoroutes recipe round-20 sequence update,
  round-20 proof+owed register; autoroutes leg
  to 03:36 IST floor + OpenSea native reject +
  W11-1..3 proof + verify.sh final tree + final
  re-drive/matrix + phone verdict still owed, none
  closed by prose). Skill 5,556->5,851 lines,
  copies identical (custom-skills = .agents,
  sha256 02599ca3...). Guide and TIMELINE counts
  in ledger round-20 entry. Version unbumped
  0.10.36/code58; floors autoroutes 03:36 IST +
  mega 06:27 IST 20 Dec, no early final.
  Re-count/re-hash at final.

- **Autoroutes targeted rerun / interim release
  (findings/executable-autoroutes.md, ledger
  00:57 reclaim / 00:58 interim release IST
  20 Dec):** autoroutes reclaimed VM after
  wave25's release (CLEAN 3,454 then current)
  for a targeted rerun -- BUILD SUCCESSFUL,
  targeted proof only, no full-suite claim,
  autoroutes not closed. VM released interim
  to wave26 00:58 IST; autoroutes continues
  audit/deepening to 03:36 IST 20 Dec floor,
  reclaims after WAVE26_DONE, no early final.
  Per-provider scope as round-14/15/16/17/18/
  19/20 (Relay same-chain comparison honest,
  STON.fi broadcast unproven, no real-funds
  broadcast).
- **Wave26 visual CLOSE (findings/wave26-visual.md,
  ledger 00:53 start / 00:55 local / 00:59 VM
  claim / 01:10 CLOSE IST 20 Dec, ~12.4h/18h):**
  5 finer fitted-whole/inherited-ink groups in
  17 files + 1 capture-found (info-row reflow
  fitted whole x44 AddToken/Approvals/
  Collectibles/Positions/Replacement/Result/
  Send/Settings/Simulation, value stacks
  full-width when it cannot fit beside label;
  CopyToast bodyMedium + snackbar strong action
  bodyMedium/explicit inverse ink + HouseDialog
  title onSurface + HouseMenuItem strongColors
  opt-in Accounts/Collectibles/Send/Onboarding/
  picker, default off so home/Activity
  unchanged; HousePrimary/Secondary/TextButton
  + AddressBlock/Receive settle explicit
  conditional ink; Learn titles/Send hero/
  Result stepper/Onboarding chip identity/money
  ink; FieldComposition label `color =
  labelColor`; capture-found menu-popup hijack
  -> fixture renders menu items inline); pins
  Wave26VisualTest 5; sync 19/19 hash-verified
  x3, compile/targeted Wave26+25/lint/assemble/
  install Success x2 x2 rounds all EXIT0,
  universal 2d5de9ad..., captures Wave26 9/9
  x2 rounds pulled+judged connect3h/wave26/
  shots/contact-wave26.png, FATAL 0 x2. Full
  unit tally 3,459 NOT clean (expect 3,459
  stated first; round1 1 live external
  TokenRegistryLive, round2 2 live external
  SwapForkLive + SwapQuoteLive LI.FI) -- clean
  3,459 rerun OWED autoroutes final before
  03:36 IST floor; clean 3,454 superseded
  history, never current claim, and 3,459 must
  not be cited clean. First compile failed
  settle-comment brace, fixed+resync. VM disk
  919M free at close, freed regenerable
  wave26-apks/staging only. Homepage/frozen/
  strings untouched (Portfolio 167c5ffe...,
  Defense 3b95b4d3..., HouseRow home default
  titleMaxLines=2 kept), no new strings,
  WAVE26_DONE, VM released to autoroutes
  (floor 03:36 IST; any autoroutes code change
  reopens the clean rerun).
- **Skill conversion (round 21, 20 Dec night):**
  autoroutes targeted interim release + wave26
  CLOSE tally 3,459 NOT clean converted in
  sequence (mega intro round-21, finer
  catalogue wave26, autoroutes recipe round-21
  sequence update, round-21 proof+owed register;
  clean 3,459 rerun owed autoroutes final
  before 03:36 IST floor + OpenSea native
  reject + W11-1..3 proof + verify.sh final
  tree + final re-drive/matrix + phone verdict
  still owed, none closed by prose). Skill
  5,851->6,163 lines, copies identical
  (custom-skills = .agents, sha256
  8d4fa389...). Guide and TIMELINE counts in
  ledger round-21 entry. Version unbumped
  0.10.36/code58; floors autoroutes 03:36 IST +
  mega 06:27 IST 20 Dec, no early final.
  Re-count/re-hash at final.

- **Autoroutes interim tally / release
  (findings/executable-autoroutes.md, ledger
  01:16 reclaim / 01:20 interim release IST
  20 Dec):** autoroutes reclaimed VM after
  wave26's release (tally 3,459 NOT clean then
  current, clean rerun owed) for that clean
  full-unit rerun expect 3,459 -- interim
  release full unit 3,459 tally with 3 fails,
  all LI.FI HTTP 429 live external, lint
  EXIT0. Not clean, no route/visual defect
  named, autoroutes not closed. VM released
  interim to wave27 01:20 IST; autoroutes
  continues audit/deepening to 03:36 IST
  20 Dec floor, reclaims after WAVE27_DONE,
  no early final. Per-provider scope as
  round-14/15/16/17/18/19/20/21 (Relay
  same-chain comparison honest, STON.fi
  broadcast unproven, no real-funds broadcast).
- **Wave27 visual CLOSE (findings/wave27-visual.md,
  ledger 01:11 start / 01:12 local / 01:21 VM
  claim / 01:30 CLOSE IST 20 Dec, ~12.75h/18h):**
  5 finer safety-control/inherited-ink/fitted-
  whole groups in 12 files (HouseAckRow +
  Onboarding backup ack Checkbox and biometric
  Switch + Settings safety Switch explicit house
  CheckboxDefaults/SwitchDefaults primary/
  onPrimary checked, variant/outline/
  surfaceVariant unchecked+disabled, replacing
  Material library defaults; Collectibles
  hide-menu EyeOff x2 + ReplacementReview
  cancelled check + ResultScreen Clock/Alert
  medallion glyphs explicit onSurface tint,
  NavTabIcon left as NavigationBarItem declared
  colours; AppRoot nav label selected primary /
  unselected onSurfaceVariant exactly as
  declared, Scan spinner primary, BatchSend/
  Send divider outlineVariant hairline;
  DesignF4 ui.HouseRow title/subtitle uncapped,
  subtitle bodyMedium/onSurface, last grey-small
  capped row species, home default 2 untouched;
  Collectibles tile + NftMarketplace listing
  name step down titleMedium->titleSmall at
  fontScale>1.15 inside recorded 2-line tile
  cap, cap still bounds extreme 320dp/font2.0
  fixture tail); pins Wave27VisualTest 5; sync
  14/14 hash-verified, compile/targeted
  Wave27+26/lint/assemble/install Success x2
  all EXIT0, universal 3b3b5105..., captures
  Wave27 9/9 pulled+judged connect3h/wave27/
  shots/contact-wave27.png, FATAL 0. Full unit
  CLEAN 3,464/3,464 failures=0 errors=0
  skipped=0 (expect 3,464 stated first) -- this
  clean run supersedes/discharges the owed
  clean 3,459 rerun; tally 3,459 (wave26 +
  autoroutes 01:20 LI.FI 429) and clean 3,454/
  3,449/3,444 are superseded history, never
  current claim. First vm-run transfer 0-byte
  background-precedence race, re-transferred
  hash-verified. VM disk 913M free at close,
  freed regenerable wave27-apks/staging only.
  Homepage/frozen/strings untouched (Portfolio
  167c5ffe..., Defense 3b95b4d3..., HouseRow
  home default titleMaxLines=2 kept), no new
  strings, WAVE27_DONE, VM released to
  autoroutes (floor 03:36 IST; any autoroutes
  code change reopens a clean rerun).
- **Skill conversion (round 22, 20 Dec night):**
  autoroutes interim tally + wave27 CLOSE CLEAN
  3,464 converted in sequence (mega intro
  round-22, finer catalogue wave27, autoroutes
  recipe round-22 sequence update, round-22
  proof+owed register; clean debt superseded by
  3,464 clean, autoroutes leg to 03:36 IST floor
  + OpenSea native reject + W11-1..3 proof +
  verify.sh final tree + final re-drive/matrix
  + phone verdict still owed, none closed by
  prose). Skill 6,163->6,474 lines, copies
  identical (custom-skills = .agents, sha256
  633ec85b...). Guide and TIMELINE counts in
  ledger round-22 entry. Version unbumped
  0.10.36/code58; floors autoroutes 03:36 IST +
  mega 06:27 IST 20 Dec, no early final.
  Re-count/re-hash at final.

- **Autoroutes targeted release
  (findings/executable-autoroutes.md, ledger
  01:39 reclaim / 01:40 interim release IST
  20 Dec):** autoroutes reclaimed VM after
  wave27's release (CLEAN 3,464 then current)
  for a targeted rerun -- interim release
  targeted BUILD SUCCESSFUL. Targeted proof
  only, no full-suite claim, autoroutes not
  closed. VM released interim to wave28 01:40
  IST; autoroutes continues audit/deepening to
  03:36 IST 20 Dec floor, reclaims after
  WAVE28_DONE, no early final. Ledger tail
  also carries 01:54 IST autoroutes reclaim /
  01:55 IST interim release entries after the
  wave28 close entry (timestamps as written;
  targeted BUILD SUCCESSFUL, VM released). Per-provider scope as
  round-14/15/16/17/18/19/20/21/22 (Relay
  same-chain comparison honest, STON.fi
  broadcast unproven, no real-funds broadcast).
- **Wave28 visual CLOSE (findings/wave28-visual.md,
  ledger 01:31 start / 01:40 local / 01:47 VM
  claim / 02:05 CLOSE IST 20 Dec, ~13.6h/18h):**
  5 finer library-default/inherited-ink groups
  in 5 files (DappSheets connect RadioButton --
  the one real RadioButton in main, outside
  ui/ so wave27 census missed it -- explicit
  RadioButtonDefaults selected primary /
  unselected outline / disabled variant;
  InAppBrowser LinearProgressIndicator, only
  LPI in main, primary on surfaceVariant;
  FieldComposition placeholder/supporting/
  leading/trailing icon colours pinned house
  ink + label bare Text -> bodyMedium fitted;
  HouseKit IconButton colours, HouseDialog
  iconContentColor, HouseSnackbarHost
  dismissActionContentColor + 9 surface
  contentColor pairings selector/search/banner/
  state/status-chip/select-chip/status-pill/
  filter/strip; AppRoot root/nav surface
  content ink + NavigationBarItem disabled
  colours); pins Wave28VisualTest 5; sync 7/7
  hash-verified, compile/targeted
  Wave28+27+18+26/lint/assemble/install
  Success x2 all EXIT0, universal e26990b4...,
  captures Wave28 9/9 pulled+judged connect3h/
  wave28/shots/contact-wave28.png, FATAL 0.
  Full unit CLEAN 3,469/3,469 failures=0
  errors=0 skipped=0 (expect 3,469 stated
  first); first run tally 3,469 with 3 fails
  (Wave18 onSurfaceVariant ban + Wave26
  field-label phrase stale pins fixed
  in-source, TokenRegistryLive RpcException
  external), rerun clean -- named, not hidden.
  Clean 3,464 and earlier tallies/cleans are
  superseded history, never current claim. VM
  disk 903M free at close, freed regenerable
  wave28-apks/staging only. Homepage/frozen/
  strings untouched (Portfolio 167c5ffe...,
  Defense 3b95b4d3..., HouseRow home default
  titleMaxLines=2 kept), no new strings,
  WAVE28_DONE, VM released to autoroutes
  (floor 03:36 IST; any autoroutes code change
  reopens a clean rerun).
- **Skill conversion (round 23, 20 Dec night):**
  autoroutes targeted release + wave28 CLOSE
  CLEAN 3,469 converted in sequence (mega intro
  round-23, finer catalogue wave28, autoroutes
  recipe round-23 sequence update, round-23
  proof+owed register; autoroutes leg to
  03:36 IST floor + OpenSea native reject +
  W11-1..3 proof + verify.sh final tree +
  final re-drive/matrix + phone verdict still
  owed, none closed by prose). Skill
  6,474->6,786 lines, copies identical
  (custom-skills = .agents, sha256
  af8b2c11...). Guide and TIMELINE counts in
  ledger round-23 entry. Version unbumped
  0.10.36/code58; floors autoroutes 03:36 IST +
  mega 06:27 IST 20 Dec, no early final.
  Re-count/re-hash at final.

- **Autoroutes targeted release
  (findings/executable-autoroutes.md, ledger 01:54 reclaim
  / 01:55 interim release IST 20 Dec):** autoroutes
  reclaimed VM (ledger wording: wave28 released clean
  3,469; entries after the wave28 close entry, timestamps
  as written, already noted round 23) for a targeted rerun
  -- interim release targeted BUILD SUCCESSFUL. Targeted
  proof only, no full-suite claim, autoroutes not closed.
  VM released interim; wave29 claimed it sequential 02:11
  IST; autoroutes continues audit/deepening to 03:36 IST
  20 Dec floor, reclaims after WAVE29_DONE, no early
  final. The 01:54/01:55 pair is sequenced once, into
  wave29, not a second reclaim. Per-provider scope as
  round-14/15/16/17/18/19/20/21/22/23 (Relay same-chain
  comparison honest, STON.fi broadcast unproven, no
  real-funds broadcast).

- **Wave29 visual CLOSE (findings/wave29-visual.md,
  ledger 01:53 start / 02:10 local / 02:11 VM claim /
  02:25 CLOSE IST 20 Dec, ~14.0h/18h):** 5 finer
  screen-Surface content-ink groups, 35 contentColor
  pairings in 17 files (control/toast/badge/safety:
  segment track, CopyToast inverse, WatchBadge tertiary,
  ScamGate, Settings impact track, Scan loading; keypad
  back/digit keys + denom chip; identity/result: Receive
  network chip, Discover identity disc, Result step node +
  medallion, Replacement medallion; QR/address/onboarding:
  AddressBlock QrCard + QR card, Receive QR x3, watch
  doorway, view-only badge, seed chip + cells;
  banner/panel/scrim/disc: InAppBrowser note + connected,
  Send contact chip + fee panel, Collectibles scrim
  badges/options disc/chain badge, NftMarketplace chain
  badge/word/price pill/buy bar); census bare Text 1
  intentional picker default, Icon no-tint 1 nav declared,
  raw controls 0 outside kit; intentional left Skeleton
  x4, HouseRow home 2, picker default, nav glyph, Defense
  frozen; pins Wave29VisualTest 5; sync 19/19
  hash-verified, compile/targeted
  Wave29+28+27+18/lint/assemble/install Success x2 all
  EXIT0, universal d4a3b9fa..., captures Wave29 9/9
  pulled+judged connect3h/wave29/shots/contact-wave29.png,
  FATAL 0. Full unit CLEAN 3,474/3,474 failures=0 errors=0
  skipped=0 (expect 3,474 stated first). Clean 3,469 and
  earlier tallies/cleans are superseded history, never
  current claim. VM disk 898M free at close, freed
  regenerable wave29-apks/staging only.
  Homepage/frozen/strings untouched (Portfolio
  167c5ffe..., Defense 3b95b4d3..., HouseRow home default
  titleMaxLines=2 kept), no new strings, WAVE29_DONE, VM
  released to autoroutes (floor 03:36 IST; any autoroutes
  code change reopens a clean rerun).

- **Skill conversion (round 24, 20 Dec night):**
  autoroutes targeted release + wave29 CLOSE CLEAN 3,474
  converted in sequence (mega intro round-24, finer
  catalogue wave29, autoroutes recipe round-24 sequence
  update, round-24 proof+owed register; autoroutes leg to
  03:36 IST floor + OpenSea native reject + W11-1..3 proof
  + verify.sh final tree + final re-drive/matrix + phone
  verdict still owed, none closed by prose). Skill
  6,786->6,991 lines, copies identical (custom-skills =
  .agents, sha256 e4bf9234...). Guide and TIMELINE counts
  in ledger round-24 entry. Version unbumped
  0.10.36/code58; floors autoroutes 03:36 IST + mega 06:27
  IST 20 Dec, no early final. Re-count/re-hash at final.

- **Autoroutes targeted release
  (findings/executable-autoroutes.md, ledger 02:04 reclaim
  / 02:05 interim release IST 20 Dec):** autoroutes
  reclaimed VM (ledger wording: wave29 released clean
  3,474; entries after the round-24 docs entry, timestamps
  as written) for a targeted rerun -- interim release
  targeted BUILD SUCCESSFUL. Targeted proof only, no
  full-suite claim, autoroutes not closed. VM released
  interim; wave30 claimed it sequential (claim entry
  timestamped 02:02 IST as written, referencing the 02:05
  release); autoroutes continues audit/deepening to 03:36
  IST 20 Dec floor, reclaims after WAVE30_DONE, no early
  final. Per-provider scope as
  round-14/15/16/17/18/19/20/21/22/23/24 (Relay same-chain
  comparison honest, STON.fi broadcast unproven, no
  real-funds broadcast).

- **Wave30 visual CLOSE (findings/wave30-visual.md,
  ledger 02:02 start/local/claim as written / 02:21 CLOSE
  IST 20 Dec, ~13.9h/18h):** 5 finer-defect groups in 14
  files (pull-refresh refreshing disc opt-in Collectibles
  -- normal-motion isRefreshing rendered nothing before,
  home/Activity default off unchanged; Learn image-failure
  thumb source-initial fallback + reader hero collapse on
  error, no blank slab; HouseRow subtitleMono xpub address
  bodySmall 14sp -> bodyMedium.asMono(), home subtitle
  grey-small + titleMaxLines=2 untouched; ripple clip to
  silhouette + paired-ink on selected chip/scrim disc/
  accent chip/denom pill/contact chip/selector row/Learn
  search+refresh/Settings choices, HouseSelectChip wrapLabel
  opt-in so yielded Solana/SwapPicker unchanged; Box-ground
  paired content ink providers swipe reveal/foreground,
  Positions hero, DoorwayHero gradient, Collectibles/
  marketplace gradient art, token avatar/empty/gradient
  discs, HouseMenuDisc, GlobalSearch discs -- wave29 closed
  Surface, Box species left); census bare Text 1 intentional
  picker default, style-no-colour 0, Icon no-tint 1 nav
  declared, Surface no-contentColor 4 Skeleton decorative,
  raw controls 0 outside kit; intentional left HouseRow
  home 2 + subtitle grey-small, picker default, nav glyph,
  Learn/tile/badge/segment/stepper caps, Skeleton, NonEvm +
  SwapPicker, Defense frozen; pins Wave30VisualTest 5; sync
  17/17 hash-verified (17th = StaticGatesRetest10hTest
  stale-pin fix), compile/targeted Wave30+29/lint/assemble/
  install universal never arm64 all EXIT0/Success, universal
  d6241c5e... (123M), final test APK 93953533..., captures
  Wave30 9/9 pulled hash-verified tgz 02fbdac0... + judged
  connect3h/wave30/shots/contact-wave30.png (1006fb52...),
  FATAL 0. Full unit first tally 3,479 with 1 stale pin
  (StaticGatesRetest10hTest.fixedClickablesCarryRoles Send
  contact chip exact-string, updated to clip+paired-ripple
  form, count unchanged), rerun CLEAN 3,479/3,479
  failures=0 errors=0 skipped=0 (expect 3,479 stated first).
  Clean 3,474 and earlier tallies/cleans are superseded
  history, never current claim. Capture limits named:
  spinner arc first-frame dot in stills, motion unproven by
  stills; Learn fallback + ripple paired ink pin+code only;
  fixture fixes title-under-disc + chip Row squeeze
  (FlowRow). VM disk 902M free start -> 762M free close,
  freed regenerable wave29/wave28 APK dirs only.
  Homepage/frozen/strings untouched (Portfolio 167c5ffe...,
  Defense 3b95b4d3..., HouseRow home default
  titleMaxLines=2 kept), no new strings, WAVE30_DONE, VM
  released to autoroutes (floor 03:36 IST; any autoroutes
  code change reopens a clean rerun).

- **Skill conversion (round 25, 20 Dec night):**
  autoroutes targeted release + wave30 CLOSE CLEAN 3,479
  converted in sequence (mega intro round-25, finer
  catalogue wave30, autoroutes recipe round-25 sequence
  update, round-25 proof+owed register; autoroutes leg to
  03:36 IST floor + OpenSea native reject + W11-1..3 proof
  + verify.sh final tree + final re-drive/matrix + phone
  verdict still owed, none closed by prose). Skill
  6,991->7,246 lines, copies identical (custom-skills =
  .agents, sha256 f5e5cae7...). Guide and TIMELINE counts
  in ledger round-25 entry. Version unbumped
  0.10.36/code58; floors autoroutes 03:36 IST + mega 06:27
  IST 20 Dec, no early final. Re-count/re-hash at final.


- **Autoroutes targeted release (findings/executable-autoroutes.md,
  ledger 02:30 reclaim / 02:31 interim release IST 20 Dec):**
  autoroutes reclaimed VM (ledger wording: wave30 released clean
  3,479) for a targeted rerun -- interim release targeted BUILD
  SUCCESSFUL. Targeted proof only, no full-suite claim, autoroutes
  not closed. VM released to wave31, which claimed it sequential
  (02:31 IST); autoroutes continues audit/deepening to 03:36 IST 20
  Dec floor, reclaims after WAVE31_DONE, no early final.
  Per-provider scope as round-14/15/16/17/18/19/20/21/22/23/24/25
  (Relay same-chain comparison honest, STON.fi broadcast unproven,
  no real-funds broadcast).

- **Wave31 visual CLOSE (findings/wave31-visual.md, ledger 02:22
  start / 02:24 local / 02:31 claim / 02:41 CLOSE IST 20 Dec,
  ~14.2h/18h):** 5 finer-defect groups in 19 files (kit control
  ripple HouseDetailsExpander/HouseAckRow toggleable/HouseStatusPill
  clip + paired ink, resting byte-identical; safety
  toggle/selectable ripple Settings DefenseToggleRow, Onboarding
  biometric + backup-ack, Positions validator selectable,
  PoisoningTakeover compare expander, clip to card/control radius +
  paired ink; identity row ripple About back box + rows, Contacts
  activity, Discover dapp, GlobalSearch asset, Learn live/bundled
  article, Licences, Accounts group/account/watch, InAppBrowser
  note-dismiss, clip to group-card radius + paired ink; money/tile
  ripple Receive asset/amount/index, Send fee panel, AddressBlock
  address panel, Collectibles tile combinedClickable, NftMarketplace
  tile, Onboarding word cell + phrase copy box, and Receive QR
  tap-to-enlarge indication null so no ripple paints over QR
  modules; theme LocalTextSelectionColors +
  LocalOverscrollConfiguration scheme-paired primary handle/tint +
  overscroll glow in BawaWalletTheme, resting unchanged --
  wave30 closed filled-silhouette ripple, row/toggle/selectable/tile
  species left); census bare Text 1 intentional picker default, Icon
  no-tint 1 nav declared, Surface no-contentColor 4 Skeleton
  decorative, AsyncImage no-onError 0, maxLines=1 10 fitted,
  bodySmall/labelSmall only large-font step-downs + home WatchBadge
  default; intentional left HouseRow home 2 + subtitle grey-small,
  picker/menu/snackbar/status-chip/filter/segment defaults, nav
  glyph, Learn/tile/badge/stepper caps, Skeleton, DesignF4 home row,
  NonEvm + SwapPicker, Defense frozen; pins Wave31VisualTest 5; sync
  21/21 hash-verified, compile/targeted
  Wave31+30/lint/assemble/install universal never arm64 all
  EXIT0/Success, universal b4a6e36c... (123M), test APK 8e10058e...,
  captures Wave31 9/9 pulled hash-verified tgz c111006a... + judged
  connect3h/wave31/shots/contact-wave31.png (1221c07b...), FATAL 0.
  Full unit tally 3,484 (expect 3,484 stated first), NOT clean:
  first run 1 live failure SwapForkLiveTest.endToEndSwapOnBaseFork
  (live LI.FI/anvil fork), rerun 1 live failure
  TokenRegistryLiveTest.everyBundledTokenMatchesChain (Polygon RPC
  HTTP 401; SwapFork passed on rerun); non-live clean both runs
  (3,483/3,484, failures=1 errors=0 skipped=0, only the rotating
  live-external failure); clean 3,484/3,484 rerun OWED. Clean 3,479
  (wave30 tree) and earlier tallies/cleans are superseded history,
  never current claim. Capture limits named: row/tile/toggle ripples
  beyond the ack pin+code only (stills hold ack pressed only,
  rounded clipped wash inside card judged all geometries); theme
  selection/overscroll pin+code only; QR no-ripple pin+code only. VM
  disk 766M free start -> 755M free close, freed regenerable
  wave30/wave29 APK dirs only. Homepage/frozen/strings untouched
  (Portfolio 167c5ffe..., Defense 3b95b4d3..., HouseRow home default
  titleMaxLines=2 kept), no new strings, WAVE31_DONE, VM released to
  autoroutes (floor 03:36 IST; clean rerun owed, any autoroutes code
  change reopens it).

- **Skill conversion (round 26, 20 Dec night):** autoroutes targeted
  release + wave31 CLOSE tally 3,484 NOT clean converted in sequence
  (mega intro round-26, finer catalogue wave31, autoroutes recipe
  round-26 sequence update, round-26 proof+owed register; clean
  3,484/3,484 rerun OWED, autoroutes leg to 03:36 IST floor +
  OpenSea native reject + W11-1..3 proof + verify.sh final tree +
  final re-drive/matrix + phone verdict still owed, none closed by
  prose). Skill 7,246->7,472 lines, copies identical (custom-skills
  = .agents, sha256 91545184...). Guide and TIMELINE counts in
  ledger round-26 entry. Version unbumped 0.10.36/code58; floors
  autoroutes 03:36 IST + mega 06:27 IST 20 Dec, no early final.
  Re-count/re-hash at final.


- **Autoroutes clean release (findings/executable-autoroutes.md,
  ledger 02:49 reclaim / 02:52 interim release IST 20 Dec):**
  autoroutes reclaimed VM (ledger wording: wave31 tally 3,484 not
  clean) for the clean full-unit rerun owed from round 26 -- interim
  release CLEAN full unit 3,484/3,484, lint EXIT0. That discharges the
  round-26 clean-rerun debt on the wave31 tree; autoroutes not closed.
  VM released to wave32, which claimed it sequential (02:52 IST);
  autoroutes continues audit/deepening to 03:36 IST 20 Dec floor,
  reclaims after WAVE32_DONE, no early final. Per-provider scope as
  round-14/15/16/17/18/19/20/21/22/23/24/25/26 (Relay same-chain
  comparison honest, STON.fi broadcast unproven, no real-funds
  broadcast).

- **Wave32 visual CLOSE (findings/wave32-visual.md, ledger 02:42
  start / 02:45 local / 02:52 claim / 03:03 CLOSE IST 20 Dec,
  ~14.55h/18h):** 5 finer-defect groups in 7 files (row state
  affordance/semantics: HouseRow opt-in
  selected/stateDescription/chevronExpanded/role defaults null/Button
  so home + every other caller unchanged, SearchAssetRow expanded
  opt-in, Settings currency RadioButton+selected, Settings RPC
  expander state + up/down chevron, GlobalSearch family state +
  chevron; connect radio single-node DappSheets clip + paired ripple
  and RadioButton onClick=null, one TalkBack stop for one choice;
  long-press rename labels Accounts watch row onLongClickLabel + custom
  action and account row label, reusing accounts_rename; disc/
  duplicate-row ripple HouseIconButton disc clipped to CircleShape,
  DesignF4 HouseRow clipped to card radius + paired onSurface ink;
  container defaults AppRoot Scaffold container/content colour,
  HouseDialog tonalElevation pinned, HouseMenuItem house lg content
  padding, HouseSnackbarHost dismiss slot when withDismissAction set,
  resting unchanged except menu margin + dialog wash removal); census
  bare Text 1 real picker default, style-no-colour 0, Icon no-tint 1
  nav declared, Surface no-contentColor 4 Skeleton decorative,
  AsyncImage no-onError 0, maxLines finite caps tile/learn/nav/fitted,
  clickable no-indication 9; intentional left HouseRow home 2 +
  subtitle grey-small, picker/menu/snackbar/status-chip/filter/
  segment defaults, nav glyph, Learn/tile/badge/stepper caps,
  Skeleton, NonEvm + SwapPicker, Defense frozen; pins
  Wave32VisualTest 5; sync 9/9 then 12/12 hash-verified (3 stale-pin
  test files added), compile/targeted Wave32+31/lint/assemble/install
  universal never arm64 all EXIT0/Success, universal 4152d600...
  (123M), test APK c82e7fe7..., captures Wave32 9/9 pulled
  hash-verified tgz 6e31a72c... + judged
  connect3h/wave32/shots/contact-wave32.png (b6181ac3...), FATAL 0.
  Full unit CLEAN 3,489/3,489 failures=0 errors=0 skipped=0 (expect
  3,489 stated first); first run 4 failures named: 3 stale pins
  (RecheckFixF5 contentDescription budget 78->79 family chevron,
  Makeover3B7 raw-button total 8->9 snackbar dismiss IconButton
  kit-internal, StaticGates HouseRow role-parameter form) + 1 live
  TokenRegistryLiveTest Polygon RPC; stale pins fixed test-only,
  resync 12/12, rerun clean. Clean 3,484 (autoroutes release, wave31
  tree) and earlier tallies/cleans are superseded history, never
  current claim. Capture limits named: row selected/state,
  connect-radio single node, long-press labels, container defaults
  pin+code only (stills show chevron/check/disc species; expanded up /
  collapsed down, selected check whole, pressed disc ripple circular
  judged all geometries); menu padding/dialog wash/snackbar dismiss
  not in stills. VM disk 754M free start -> 748M free close, freed
  regenerable wave31/wave30 APK dirs only. Homepage/frozen/strings
  untouched (Portfolio 167c5ffe..., Defense 3b95b4d3..., HouseRow home
  default titleMaxLines=2 kept), no new strings, WAVE32_DONE, VM
  released to autoroutes (floor 03:36 IST; any autoroutes code change
  reopens a clean rerun).

- **Skill conversion (round 27, 20 Dec night):** autoroutes clean
  release + wave32 CLOSE CLEAN 3,489/3,489 converted in sequence (mega
  intro round-27, finer catalogue wave32, autoroutes recipe round-27
  sequence update, round-27 proof+owed register; autoroutes leg to
  03:36 IST floor + OpenSea native reject + W11-1..3 proof + verify.sh
  final tree + final re-drive/matrix + phone verdict still owed, none
  closed by prose). Skill 7,472->7,694 lines, copies identical
  (custom-skills = .agents, sha256 e4b1d6fa...). Guide and TIMELINE
  counts in ledger round-27 entry.
  Version unbumped 0.10.36/code58; floors autoroutes 03:36 IST + mega
  06:27 IST 20 Dec, no early final. Re-count/re-hash at final.


- **Autoroutes final targeted release (findings/executable-autoroutes.md,
  ledger 03:10 reclaim / 03:11 interim release IST 20 Dec):**
  autoroutes reclaimed VM (ledger wording: wave32 released clean 3,489)
  for its final targeted rerun -- interim release final targeted BUILD
  SUCCESSFUL, Portfolio 167c5ffe... intact. Targeted proof only, no
  full-suite claim; autoroutes not closed early. VM released to wave33,
  which claimed it sequential (03:11 IST); autoroutes continues audit
  to 03:36 IST 20 Dec floor then EXECUTABLE_AUTOROUTES_DONE (ledger
  wording), reclaims after WAVE33_DONE, no early final. Per-provider
  scope as round-14/15/16/17/18/19/20/21/22/23/24/25/26/27 (Relay
  same-chain comparison honest, STON.fi broadcast unproven, no
  real-funds broadcast).

- **Wave33 visual CLOSE (findings/wave33-visual.md, ledger 03:05
  start+local / 03:11 claim / 03:26 CLOSE IST 20 Dec, ~14.95h/18h):** 5
  finer-defect groups in 7 files (pane titles HouseDialog/
  HouseSheetTitle paneTitle=title, heading() alone never announced the
  dialog/sheet on open; button verb fit HousePrimaryButton house xl
  padding matching secondary, primary/secondary verbs centred uncapped
  in the pill, HouseTextButton opt-in strongLabel default keeps
  home/Activity, banner action opts in + capture-found stack under
  text at large font; Learn search both header forms + Collectibles
  options single node, icon decorative, verb bodyMedium wraps whole,
  label hoisted, no two TalkBack stops / no font2.0 clip; progress
  explicit species Scan size/stroke/track, pull-refresh + working
  track, working stroke, browser linear round cap
  RingStroke/IconDisc/TintStrong; snackbar dismiss ripple clipped to
  circle, action extraLarge pill, check top-aligned to first line);
  census bare Text 1 real picker default, style-no-colour 0, Icon
  no-tint 1 nav declared, Surface no-contentColor 4 Skeleton
  decorative, paneTitle 0 app-wide, heading() 26, clickable/
  combinedClickable no-role 0, raw dialog/menu/sheet/snackbar outside
  kit 0, raw buttons outside kit 1 frozen-Defense wrapper, progress 4;
  intentional left HouseRow home 2 + subtitle grey-small, picker/menu/
  snackbar/chip/segment defaults, nav glyph + damped label, Learn/
  tile/badge/stepper caps, Skeleton, WatchBadge home, NonEvm +
  SwapPicker, Defense frozen; pins Wave33VisualTest 5; sync 9/9 then
  10/10 hash-verified (stale-pin test/comment + banner fix),
  compile/targeted Wave33+32/lint/assemble/install universal never
  arm64 all EXIT0/Success, universal fac5c0fc... (123M), test APK
  488e0dea..., captures Wave33 9/9 pulled hash-verified tgz 308c98b6...
  + judged connect3h/wave33/shots/contact-wave33.png (f69a659b...),
  FATAL 0. Full unit tally 3,494 (expect 3,494 stated first), NOT
  clean: run 1 failures=5 (2 stale pins mine: RecheckFixF5 cd-null
  budget 79->81 Learn search glyphs, Wave19 "search verb whole"
  comment, fixed test/comment-only; 3 live swap CrossExecution/
  SwapFork/SwapQuote LI.FI IllegalStateException), rerun + final-tree
  run failures=3 same live swap only, non-live clean 3,491/3,494,
  clean rerun OWED when LI.FI live legs pass. Clean 3,489 (wave32
  tree) and earlier tallies/cleans are superseded history, never
  current claim. Capture limits named: pane titles, search/options
  single node, snackbar dismiss/action/check pin+code only (stills
  show title/verbs/banner/progress; sheet title + long verbs centred
  whole, Review stacked at large font judged all geometries); spinner
  arc first-frame dot in stills, motion unproven by stills. VM disk
  606M free at close, freed regenerable wave32/wave31 APK dirs only.
  Homepage/frozen/strings untouched (Portfolio 167c5ffe..., Defense
  3b95b4d3..., HouseRow home default titleMaxLines=2 kept), no new
  strings, WAVE33_DONE, VM released to autoroutes (floor 03:36 IST;
  clean rerun owed, any autoroutes code change reopens it).

- **Skill conversion (round 28, 20 Dec night):** autoroutes final
  targeted release + wave33 CLOSE tally 3,494 NOT clean converted in
  sequence (mega intro round-28, finer catalogue wave33, autoroutes
  recipe round-28 sequence update, round-28 proof+owed register;
  clean 3,494/3,494 rerun OWED, autoroutes leg to 03:36 IST floor +
  OpenSea native reject + W11-1..3 proof + verify.sh final tree +
  final re-drive/matrix + phone verdict still owed, none closed by
  prose). Skill 7,694->7,918 lines, copies identical (custom-skills
  = .agents, sha256 5f55d364...). Guide and TIMELINE counts in
  ledger round-28 entry. Version unbumped 0.10.36/code58; floors
  autoroutes 03:36 IST + mega 06:27 IST 20 Dec, no early final.
  Re-count/re-hash at final.



- **EXECUTABLE_AUTOROUTES_DONE (findings/executable-autoroutes.md,
  ledger 03:37 IST 20 Dec, worker floor 03:36 IST honoured, start
  21:36 IST 19 Dec):** autoroutes programme COMPLETE as scoped, VM
  released to wave34. Backend-ours recipe (frontend-theirs re-skins
  route list/review/result only, never a gate/label/warning/status
  word): Relay cross-chain executable (sealed plan, exact
  approve?+deposit steps, depository admitted per chain, ABI decode
  depositNative/depositErc20, orderId/orderData binding input/
  output/recipient/min/expected/calls-empty/deadline/refunds-owner,
  exact approve, status by requestId poll v3, two-leg
  result/Activity, only success=received / refund=refunded);
  gas.zip native refuel executable with estimate-acknowledgement
  (strict deposit decode, short-id/recipient/value/target admitted
  per evidenced origin only, disabled/unproven origins comparison/
  refused, $0.25-$50 USD bounds, expiry, unknown net never Best,
  expected = estimate never minimum in review + result, explicit
  ack gate, status by deposit hash + outbound proof before
  received); STON.fi allowlisted executable (router allowlist v1 +
  v2.2 evidenced only, local TON cell builder + decode-back, v1 op
  0x25938561 / v2 op 0x6664de2a, pTON v1/v2 bodies, jetton offer
  0x0f8a7ea5 forward-payload swap body, ask-wallet tonapi proof,
  gas caps, impact/severe gates, review + swipe/tap + step-up,
  signed-BoC decode-back, history/status by queryId, no referral);
  Jupiter swipe sharing confirm enablement/action; ranking/failover
  concurrent LI.FI+Relay+gas.zip(native) failure-isolated, ranked
  net-of-gas (relayer already in output, never double-counted),
  best executable auto-selected, route list selectable; gates/swipe/
  warnings unweakened (sealed plans + decode + destination/status
  legs + review binding built before any executable flag flipped).
  Proof: live quotes paced + CrossExecution validate PASS, Anvil
  fork origin-leg Relay + gas.zip deposit receipts ok (status
  non-terminal fork-only), STON sign-test decode-back, tamper drops
  to comparison, CLEAN full unit 3,484/3,484 on autoroutes tree +
  targeted final BUILD SUCCESSFUL, captures 7/7, homepage/frozen
  intact. Honest limits carried: destination fill NOT proven
  (single-chain fork origin leg only, no real-funds broadcast any
  provider); Relay same-chain comparison-only (nested approvals) +
  v2 deprecated/throttled/retired 23 Feb 2027, v3 needs key
  (embedded keys forbidden, owner decision, Relay never sole
  route); gas.zip estimate never minimum; STON.fi no mainnet
  broadcast; verify.sh stage0 only, Wave15 secret-scan fixtures
  adjudication owed.

- **Wave34 visual CLOSE (findings/wave34-visual.md, ledger 03:29
  local / 03:37 claim / 04:04 CLOSE IST 20 Dec, ~15.6h/18h):** 5
  finer-defect groups in 20 files (ripple leftovers HouseRow ambient
  ink, HouseStatusChip/HouseFilterButton clickable before Surface
  square-over-pill, HouseSelectChip default unclipped,
  HouseCompactSegment ambient, StripCell square, sliding segment
  unclipped ambient -- all clipped to silhouette + paired ink, rest
  unchanged; safety-row top alignment HouseAckRow/onboarding
  backup-ack + biometric/Settings safety toggle/dApp connect radio
  top-aligned fontScale>1.15 + switch disabled border/icon pinned;
  field/search identity+disabled HouseField resting label full ink
  disabled variant, HouseSearchField disabled ink + clear gated on
  enabled; menu min-width token + snackbar action house padding/
  centred uncapped verb + HouseTextButton pill verb centred uncapped
  + capture-found strong snackbar action stacks under message at
  large font; money-figure ladder HouseMonoFigure reaches bodySmall
  whole + divider thickness Spacing.hairline 24 sites); census
  Switch 2/Checkbox 3/Radio 1, TextField 1, BasicTextField 1,
  Divider 24, Badge/Tab/Chip/Card 0, indication=null 3 intentional,
  labelSmall 7/bodySmall 10 step-downs, maxLines=1 8, ellipsis 36;
  intentional left HouseRow home 2 + subtitle grey-small, WatchBadge
  home, status/filter/select/segment/strip rest defaults, Learn/
  tile/badge/stepper caps, keypad/QR no-ripple, placeholder muted,
  NonEvm + SwapPicker, Defense frozen; pins Wave34VisualTest 5;
  sync 22/22 then 23/23 then 24/24 hash-verified (compile fix
  SegmentedControl clip import, stale APK disregarded; 2 stale-pin
  test files + snackbar fix), compile/targeted Wave34+33/lint/
  assemble/install universal never arm64 all EXIT0/Success
  final-tree run, universal f37a5e36... (123M), test APK
  9fde4e25..., captures Wave34 9/9 pulled hash-verified tgz
  8c7bceac... + judged connect3h/wave34/shots/contact-wave34.png
  (e2bbd49d...), FATAL 0. Full unit CLEAN 3,499/3,499
  failures=0 errors=0 skipped=0 (expect 3,499 stated first at local
  03:29 IST; intermediate runs 1 stale pin StaticGates HouseRow
  clickable form + 1 live TokenRegistry, run 3 clean, capture-found
  snackbar stack, run 4 1 stale pin Makeover3B7 raw-button 9->10 +
  1 live SwapFork, final-tree run 5 clean). Supersedes wave33
  NOT-clean 3,494 and clean 3,484 autoroutes tree as history, never
  current claim. Limits: ripple clip/paired ink, menu min-width
  popup, divider thickness, mono-figure ladder pin+code proven
  (stills ack/field/search/pill/chips/segment/money/snackbar; menu
  item standalone not popup). VM disk 717M free at close, freed
  regenerable only. Homepage/frozen/strings untouched (Portfolio
  167c5ffe..., Defense 3b95b4d3..., HouseRow home default
  titleMaxLines=2 HouseKit.kt:692, Wave34 grep 0 yielded/frozen/
  res), no new strings, WAVE34_DONE, VM released.

- **Skill conversion (round 29, 20 Dec night):** EXECUTABLE_
  AUTOROUTES_DONE + wave34 CLOSE CLEAN 3,499/3,499 converted in
  sequence (mega intro round-29, finer catalogue wave34, autoroutes
  recipe round-29 completion sequence, round-29 proof+owed register;
  backend-ours/frontend-theirs framing preserved, ledger->skill
  conversion explicit; owed OpenSea native-sheet reject + W11-1..3
  proof on final tree + verify.sh final tree + final re-drive/
  all-phones matrix + pump recheck + phone verdict, none closed by
  prose). Skill 7,918->8,230 lines, copies identical (custom-skills
  = .agents, sha256 5fdeda34...). Guide and TIMELINE counts in
  ledger round-29 entry. Version unbumped 0.10.36/code58; mega floor
  06:27 IST 20 Dec (autoroutes floor 03:36 IST honoured/DONE), no
  early final. Re-count/re-hash at final.

- **Wave35 visual CLOSE (findings/wave35-visual.md, ledger 04:05
  start / 04:06 local+claim / 04:19 CLOSE IST 20 Dec, ~15.9h/18h):**
  5 finer-defect groups in 5 files (header/sheet/expander/selector
  top-align HouseTopBar back/actions, HouseBigTitleHeader trailing,
  HouseSheetTitle trailing, HouseDetailsExpander chevron,
  HouseSelectorRow leading/chevron at fontScale>1.15; chip/pill/
  denom HouseStatusChip chevron paired onPrimaryContainer,
  status/select/pill top-align wrapped, HouseSelectChip/
  HouseStatusPill ellipsis-not-clip defaults, AmountKeypad denom
  padding + centred uncapped label; NonEvm bonding progress house
  colours + round cap, Skeleton contentColor + width tokens in
  Theme; NonEvm inherited identity/money/status explicit ink x46
  + NavTabIcon tint stated; StripCell top-align, HouseMenuItem
  padding xs->sm, snackbar check first-line padding,
  HouseQuickAction ripple paired onSurface); census labelSmall 8,
  bodySmall 13, onSurfaceVariant 81, maxLines=1 10, ellipsis 38,
  clickable 73, indication=null 3 intentional, LocalIndication
  ambient 1, dp literals 86, Surface-no-contentColor 13;
  intentional left HouseRow home 2 + subtitle grey-small,
  WatchBadge home, Result labelSmall step-downs, tile 2-line caps,
  keypad/QR no-ripple, placeholder muted, picker/menu strong
  opt-in defaults, Defense frozen, autoroutes files; pins
  Wave35VisualTest 5, captures Wave35CaptureTest 9; sync 7/7 then
  8/8 hash-verified the build machine (1 stale pin mine ContinuationBatch5
  Skeleton .dp census 13->1 fixed test-only), compile/targeted
  Wave35+34/lint/assemble/install universal never arm64 all
  EXIT0/Success, universal 0afa20f5... (123M), test APK
  72d57f61..., captures Wave35 9/9 pulled hash-verified tgz
  e91afd2d... + judged connect3h/wave35/shots/contact-wave35.png
  (370cb7bf...), FATAL 0. Full unit CLEAN 3,504/3,504 failures=0
  errors=0 skipped=0 (expect 3,504 stated first at start 04:05
  IST; run 1 1 stale pin mine, clean rerun). Supersedes wave34
  CLEAN 3,499 as history, never current claim. Limits:
  skeleton/strip/menu/snackbar/quick-action below capture fold,
  bonding-bar species fixture-only, inherited-ink/ripple-ink
  pin+code proven (stills header/sheet/selector/expander/chip/
  pill/denom). VM disk 712M free at close, freed regenerable
  only. Homepage/frozen/strings untouched (Portfolio 167c5ffe...,
  Defense 3b95b4d3..., HouseRow home default titleMaxLines=2 kept,
  Wave35 grep 0 autoroutes/frozen/res), no new strings,
  WAVE35_DONE, VM released.

- **Skill conversion (round 30, 20 Dec night):** wave35 CLOSE
  CLEAN 3,504/3,504 converted in sequence (mega intro round-30,
  finer catalogue wave35, round-30 proof+owed register;
  backend-ours/frontend-theirs framing preserved, ledger->skill
  conversion explicit; owed OpenSea native-sheet reject + W11-1..3
  proof on final tree + verify.sh final tree (Wave15 secret-scan
  fixtures adjudication owed) + final re-drive/all-phones matrix +
  pump recheck + phone verdict, none closed by prose). Skill
  counts/sha in ledger round-30 entry, copies identical
  (custom-skills = .agents). Guide and TIMELINE counts in ledger
  round-30 entry. Version unbumped 0.10.36/code58; mega floor
  06:27 IST 20 Dec (autoroutes floor 03:36 IST honoured/DONE), no
  early final. Re-count/re-hash at final.

- **Wave36 visual CLOSE (findings/wave36-visual.md, ledger 04:20
  start / 04:21 audit / 04:23 local+claim / 04:36 CLOSE IST
  20 Dec, ~16.1h/18h):** 5 finer-defect groups in 7 files
  (NonEvm Receive parity: QR card + enlarged sheet plate ink
  pinned QrCardColors.Ink, QR clickable no-ripple +
  receive_enlarge_qr label, enlarged/main QR width caps,
  copy/settle verbs titleMedium paired uncapped centred;
  HouseKit search glyph/clear top-align at large font, picker
  default menu option labelLarge + LocalContentColor.current
  uncapped; Discover scan top-align at large font, category-
  chip scroll fade fillMaxHeight of chip row; Widgets mascot/
  art 160/96/96 + FromToArrow 30x12 and ScamGate confirm 52
  named Theme tokens MascotArt/MascotArtSmall/ArrowWidth/
  ArrowHeight/GateButtonHeight, values unchanged; HouseAckRow
  + backup-ack + GateBullet labels weighted to wrap in
  remaining width, quiz word chip label centred uncapped);
  census labelSmall 7, bodySmall 12, onSurfaceVariant 81,
  maxLines=1 8, ellipsis 39, clickable 70 (1 ambient ripple:
  NonEvm QR), indication=null 3 intentional, dp literals 95,
  Surface-no-contentColor 2 real, Text-no-colour 1 + 4 settle
  verbs, Icon-no-tint 0; intentional left HouseRow home 2 +
  subtitle grey-small, WatchBadge home, Result/Simulation
  step-downs, tile 2-line caps, keypad/QR no-ripple,
  placeholder/muted-zero ink, picker/menu/snackbar strong
  opt-in defaults, sheet drag-handle variant ink, Defense
  frozen, autoroutes files; pins Wave36VisualTest 5, captures
  Wave36CaptureTest 9; sync 9/9 then 10/10 hash-verified
  the build machine (1 stale pin mine StaticGatesRetest10h
  fixedClickablesCarryRoles fixed test-only), compile/targeted
  Wave36+35/lint/assemble/install universal never arm64 all
  EXIT0/Success, universal a8e04b66... (123M), test APK
  1ea1a3a3..., captures Wave36 9/9 pulled hash-verified tgz
  259c5fe8... + judged connect3h/wave36/shots/contact-wave36.png
  (69df57ae...), FATAL 0. Full unit CLEAN 3,509/3,509
  failures=0 errors=0 skipped=0 (expect 3,509 stated first at
  start 04:20 IST; run 1 1 stale pin mine, clean rerun).
  Supersedes wave35 CLEAN 3,504 as history, never current
  claim. Limits: quiz chip + enlarged-QR sheet below capture
  fold / not fixture-able, menu-option/ripple-ink pin+code
  proven (stills search/picker/ack/settle/plate/chip/art). VM
  disk 705M free at close, freed regenerable only. Homepage/
  frozen/strings untouched (Portfolio 167c5ffe..., Defense
  3b95b4d3..., HouseRow home default titleMaxLines=2 kept,
  Wave36 grep 0 autoroutes/frozen/res), no new strings,
  WAVE36_DONE, VM released.

- **Skill conversion (round 31, 20 Dec night):** wave36 CLOSE
  CLEAN 3,509/3,509 converted in sequence (mega intro round-31,
  finer catalogue wave36, round-31 proof+owed register;
  backend-ours/frontend-theirs framing preserved, ledger->skill
  conversion explicit; owed OpenSea native-sheet reject +
  W11-1..3 proof on final tree + verify.sh final tree (Wave15
  secret-scan fixtures adjudication owed) + final re-drive/
  all-phones matrix + pump recheck + phone verdict, none closed
  by prose). Skill counts/sha in ledger round-31 entry, copies
  identical (custom-skills = .agents). Guide and TIMELINE
  counts in ledger round-31 entry. Version unbumped
  0.10.36/code58; mega floor 06:27 IST 20 Dec (autoroutes floor
  03:36 IST honoured/DONE), no early final. Re-count/re-hash at
  final.

- **Wave37 visual CLOSE (findings/wave37-visual.md, ledger 04:37
  start / 04:39 audit / 04:38 local+claim / 05:02 CLOSE IST 20 Dec,
  ~16.6h/18h):** 5 finer-defect groups in 7 files (Xpub receive
  parity: QR plate OnImage + QrCardColors.Ink, BoxWithConstraints
  cap min(QrDisplay, maxWidth-xl), title/address/watch/error
  explicit MAX_VALUE centred; InAppBrowser host/note/connected rows
  top-align at fontScale>1.15 with vertical padding, capture-found
  Open outside stacks under host row at large font; Licences
  chevron/pill top-align when stacked, subtitle + detail
  copyright/note/body explicit MAX_VALUE; About header back glyph
  top-align at large font, row title/subtitle explicit MAX_VALUE;
  BrandMotion scan-ripple 280/32 + qrBorderBeam 20/1 and DataShapes
  SweepArc 36/3.5 named/reused Theme tokens ScanFrame/Spacing.xxl/Ca
  rdRadius/Hairline/ArcDefault/ArcStrokeDefault, values unchanged);
  census dp literals 93 (Theme 80, SettingsHub 6, BrandMotion 4,
  DataShapes 2, Adaptive comment 1), sp 24 all Theme, alpha 42
  tokenised, maxLines=1 8, ellipsis 38, bodySmall 12 / labelSmall 7,
  onSurfaceVariant 81, clickable 70 all indication-paired, hard
  colours Theme/AppIcons only; intentional left SettingsHub named
  compact-policy constants, HouseRow home 2, fitted maxLines=1
  verbs, step-downs, tile caps, keypad/QR no-ripple, Defense frozen,
  autoroutes files; pins Wave37VisualTest 5, captures
  Wave37CaptureTest 9; sync 9/9 hash-verified the build machine x2 rounds
  (tar 54a3a2e8... then dac8826c...), compile/targeted
  Wave37+36/lint/assemble/install universal never arm64 all
  EXIT0/Success, universal 8bcb06a3... (123M), test APK e8ef953f...,
  captures Wave37 9/9 x2 pulled hash-verified (round 1 tgz
  ffaa435f... host-tower defect found+fixed, round 2 tgz
  f89a8903...) + judged connect3h/wave37/shots/contact-wave37.png
  (b3aa09e9...), FATAL 0. Full unit CLEAN 3,514/3,514 failures=0
  errors=0 skipped=0 x2 (expect 3,514 stated first at start 04:37
  IST). Supersedes wave36 CLEAN 3,509 as history, never current
  claim. Limits: Xpub QR / licence detail / browser chrome real
  screens not fixture-able whole (scroll/WebView), species + pins
  prove those. VM disk 693M free at close, freed regenerable only.
  Homepage/frozen/strings untouched (Portfolio 167c5ffe..., Defense
  3b95b4d3..., HouseRow home default titleMaxLines=2 kept, Wave37
  grep 0 autoroutes/frozen/res), no new strings, WAVE37_DONE, VM
  released.

- **Skill conversion (round 32, 20 Dec night):** wave37 CLOSE
  CLEAN 3,514/3,514 converted in sequence (mega intro round-32,
  finer catalogue wave37, round-32 proof+owed register; backend-
  ours/frontend-theirs framing preserved, ledger->skill conversion
  explicit; owed OpenSea native-sheet reject + W11-1..3 proof on
  final tree + verify.sh final tree (Wave15 secret-scan fixtures
  adjudication owed) + final re-drive/all-phones matrix + pump
  recheck + phone verdict, none closed by prose). Skill counts/sha
  in ledger round-32 entry, copies identical (custom-skills =
  .agents). Guide and TIMELINE counts in ledger round-32 entry.
  Version unbumped 0.10.36/code58; mega floor 06:27 IST 20 Dec
  (autoroutes floor 03:36 IST honoured/DONE), no early final. Re-
  count/re-hash at final.

- **Wave38 visual CLOSE (findings/wave38-visual.md, ledger 05:03
  start+claim / 05:04 local / 05:22 CLOSE IST 20 Dec,
  ~16.9h/18h):**
  5 finer-defect groups in 5 files (Accounts/AddToken/Positions/
  Discover/Contacts identity-row top-align at fontScale>1.15 +
  explicit uncapped: account avatar/check/overflow + watch badge,
  SPL/EVM preview disc + added-token Remove, protocol disc/health
  SweepArc/collateral pill/staking avatar+Stake, dApp row
  disc/chevron + detail-sheet disc, contact identicon -- all centred
  against identity/money/host/warning text wrapping tall at font2.0,
  now top-aligned first line; identity/money/disclosure/trust texts
  explicit MAX_VALUE, Positions name weighted to wrap in remaining
  width); census dp literals outside Theme/SettingsHub policy are
  policy-derived/imports only, sp Theme/Widgets defs, maxLines=1 8,
  ellipsis 38, bodySmall 12 / labelSmall 7, onSurfaceVariant 81,
  clickable clip+paired closed, hard colours Theme/AppIcons only;
  intentional left HouseRow home 2, fitted maxLines=1 verbs, step-
  downs, tile caps, keypad/QR no-ripple, Defense frozen, autoroutes
  files; pins Wave38VisualTest 5, captures Wave38CaptureTest 9; sync
  7/7 then 9/9 hash-verified the build machine x2 rounds (tar ac69a316...
  then 5f734545..., +2 stale-pin files ContinuationBatch1/2
  strengthened test-only: balance uncapped explicit MAX_VALUE),
  compile/targeted Wave38+37/lint/assemble/ install universal never
  arm64 all EXIT0/Success, universal cb703de7... (123M), test APK
  617dba2b..., captures Wave38 9/9 x2 pulled hash-verified (round1
  tgz 4d20944d..., round2 PNGs byte-identical 9/9) + judged
  connect3h/wave38/shots/contact-wave38.png (599beb2f...), FATAL 0.
  Full unit CLEAN 3,519/3,519 failures=0 errors=0 skipped=0 round2
  (expect 3,519 stated first at start 05:03 IST; round1 tally 3,519
  failures=2 stale pins mine). Supersedes wave37 CLEAN 3,514 as
  history, never current claim. Limits: real Accounts/AddToken/
  Positions/Discover/Contacts screens not fixture-able whole (VM
  state/scroll), species + pins prove those. VM disk 685M free at
  close, freed regenerable only. Homepage/frozen/strings untouched
  (Portfolio 167c5ffe..., Defense 3b95b4d3..., HouseRow home default
  titleMaxLines=2 kept, Wave38 grep 0 autoroutes/frozen/res), no new
  strings, WAVE38_DONE, VM released.

- **Skill conversion (round 33, 20 Dec night):** wave38 CLOSE
  CLEAN 3,519/3,519 converted in sequence (mega intro round-33,
  finer catalogue wave38, round-33 proof+owed register; backend-
  ours/frontend-theirs framing preserved, ledger->skill conversion
  explicit; owed OpenSea native-sheet reject + W11-1..3 proof on
  final tree + verify.sh final tree (Wave15 secret-scan fixtures
  adjudication owed) + final re-drive/all-phones matrix + pump
  recheck + phone verdict, none closed by prose). Skill counts/sha
  in ledger round-33 entry, copies identical (custom-skills =
  .agents). Guide and TIMELINE counts in ledger round-33 entry.
  Version unbumped 0.10.36/code58; mega floor 06:27 IST 20 Dec
  (autoroutes floor 03:36 IST honoured/DONE), no early final. Re-
  count/re-hash at final.

- **Wave39 visual CLOSE (findings/wave39-visual.md, ledger 05:24
  start / 05:25 local / 05:32 CLOSE IST 20 Dec, ~17.0h/18h):**
  5 finer-defect groups in 5 files (BatchSend/Collectibles/
  GlobalSearch/Settings/WatchOnly identity-row top-align at
  fontScale>1.15 + explicit uncapped: recipient heading + Remove
  and review amount/fee money row, toolbar count + Hidden /
  hidden-row thumb + Unhide / partial-failure notice + Retry,
  recents header + Clear / recent row + remove glyph /
  SearchAssetRow disc/chevron, hub identity FlowRow + avatar disc
  / custom-chain row + Remove / no-account disc, WatchOnly eye
  disc -- all centred against identity/money/notice/disclosure
  text wrapping tall at font2.0, now top-aligned first line;
  heading/fee/count/scope/notice/address/title/body/fact texts
  explicit MAX_VALUE, WatchOnly badge pill 1-line intentional);
  census unconditional CenterVertically BatchSend(2)/
  Collectibles(3)/GlobalSearch(3)/Settings(3+2 align)/WatchOnly(1),
  conditional Top-else-Center species already closed waves 37-38;
  intentional left HouseRow home 2, fitted maxLines=1 verbs/badge,
  step-downs, tile caps, keypad/QR no-ripple, Defense frozen,
  autoroutes files, HouseKit shared rows; pins Wave39VisualTest 5,
  captures Wave39CaptureTest 9; sync 7/7 hash-verified the build machine
  (tar a57b4cea...), compile/targeted Wave39+38/lint/assemble/
  install universal never arm64 all EXIT0/Success, universal
  d62cedb8... (123M), test APK 344cee46..., captures Wave39 9/9
  pulled hash-verified (tgz bc4716b0...) + judged
  connect3h/wave39/shots/contact-wave39.png (91bb6f0b...), FATAL 0.
  Full unit CLEAN 3,524/3,524 failures=0 errors=0 skipped=0 (expect
  3,524 stated first at start 05:24 IST). Supersedes wave38 CLEAN
  3,519 as history, never current claim. Limits: real BatchSend/
  Collectibles/GlobalSearch/Settings/WatchOnly screens not
  fixture-able whole (VM state/scroll), species + pins prove those;
  fixture token row name squeezes at 320 font2.0 (real
  SearchAssetRow HouseValuePair reflows). VM disk 679M free at
  close, freed regenerable only. Homepage/frozen/strings untouched
  (Portfolio 167c5ffe..., Defense 3b95b4d3..., HouseRow home default
  titleMaxLines=2 kept, Wave39 grep 0 autoroutes/frozen/res), no new
  strings, WAVE39_DONE, VM released.

- **Skill conversion (round 34, 20 Dec night):** wave39 CLOSE
  CLEAN 3,524/3,524 converted in sequence (mega intro round-34,
  finer catalogue wave39, round-34 proof+owed register; backend-
  ours/frontend-theirs framing preserved, ledger->skill conversion
  explicit; owed OpenSea native-sheet reject + W11-1..3 proof on
  final tree + verify.sh final tree (Wave15 secret-scan fixtures
  adjudication owed) + final re-drive/all-phones matrix + pump
  recheck + phone verdict, none closed by prose). Skill counts/sha
  in ledger round-34 entry, copies identical (custom-skills =
  .agents). Guide and TIMELINE counts in ledger round-34 entry.
  Version unbumped 0.10.36/code58; mega floor 06:27 IST 20 Dec
  (autoroutes floor 03:36 IST honoured/DONE), no early final. Re-
  count/re-hash at final.

- **Wave40 visual CLOSE (findings/wave40-visual.md, ledger 05:34
  start / 05:35 local / 05:43 CLOSE IST 20 Dec, ~17.2h/18h):**
  5 finer-defect groups in 5 files (Receive/LearnLiveUi/Send/
  Onboarding/NonEvm identity-row top-align at fontScale>1.15 +
  explicit uncapped: asset disc/chevron, Copy/Share glyph/verb,
  Set-amount fold, network chip; Learn header/Search, skeleton
  thumb vs bars, search field/refresh, updated stamp; simulation
  verdict, network dot/name, contact chip, fee line/chevron;
  watch doorway eye/badge/chevron, progress step/stage, biometric/
  ack labels; NonEvm header disc/symbol, chart segment/mode, SPL+
  native price/pill/range, bonding label/figure -- all centred
  against identity/money/notice/disclosure text wrapping tall at
  font2.0, now top-aligned first line; identity/verb/label/chain/
  stamp/verdict/contact/fee/title/badge/step/symbol/range/bonding/
  fiat/status texts explicit MAX_VALUE, gates untouched); census
  unconditional CenterVertically Receive(8)/LearnLiveUi(7)/Send(7)/
  Onboarding(3+2 conditional)/NonEvm(6), zero unconditional in
  claimed files after, conditional Top-else-Center species already
  closed waves 37-39; intentional left HouseRow home 2, fitted
  maxLines=1 verbs/badge, step-downs, tile caps, keypad/QR
  no-ripple, Defense frozen, autoroutes files, HouseKit shared
  rows, Skeleton.kt shared, DesignF4/DappSheets species; pins
  Wave40VisualTest 5, captures Wave40CaptureTest 9; sync 7/7
  hash-verified the build machine (tar 99211a2b...), compile/targeted
  Wave40+39/lint/assemble/install universal never arm64 all
  EXIT0/Success, universal 3b6d0e3c... (123M), test APK
  1375e005..., captures Wave40 9/9 pulled hash-verified (tgz
  4650a3c0...) + judged connect3h/wave40/shots/contact-wave40.png
  (957f332d...), FATAL 0. Full unit tally 3,529 failures=3
  errors=0 skipped=0 (expect 3,529 stated first at start 05:34
  IST), all 3 LI.FI HTTP 429 live swap tests (autoroute
  untouched), NOT CLEAN, no rerun (429 hard stop; clean rerun owed
  after the limit clears). Supersedes wave39 CLEAN 3,524 as
  history, never current claim for this tree. Limits: real
  Receive/Learn/Send/Onboarding/NonEvm screens not fixture-able
  whole (VM state/scroll), species + pins prove those; fixture
  Learn header + Network label columns squeeze at 320/Nord (real
  stackedHeader + SpaceBetween reflow). VM disk 673M free at
  close, freed regenerable only. Homepage/frozen/strings untouched
  (Portfolio 167c5ffe..., Defense 3b95b4d3..., HouseRow home default
  titleMaxLines=2 kept, Wave40 grep 0 autoroutes/frozen/res), no new
  strings, WAVE40_DONE, VM released.

- **Skill conversion (round 35, 20 Dec night):** wave40 CLOSE
  tally 3,529 failures=3 NOT CLEAN converted in sequence (mega
  intro round-35, finer catalogue wave40, round-35 proof+owed
  register; backend-ours/frontend-theirs framing preserved,
  ledger->skill conversion explicit; owed clean full-unit rerun
  after LI.FI rate limit + OpenSea native-sheet reject + W11-1..3
  proof on final tree + verify.sh final tree (Wave15 secret-scan
  fixtures adjudication owed) + final re-drive/all-phones matrix +
  pump recheck + phone verdict, none closed by prose). Skill
  counts/sha in ledger round-35 entry, copies identical
  (custom-skills = .agents). Guide and TIMELINE counts in ledger
  round-35 entry. Version unbumped 0.10.36/code58; mega floor
  06:27 IST 20 Dec (autoroutes floor 03:36 IST honoured/DONE), no
  early final. Re-count/re-hash at final.

- **Wave41 visual CLOSE (findings/wave41-visual.md, ledger 05:44
  start+claim / 05:45 local / 05:52 CLOSE IST 20 Dec,
  ~17.4h/18h):** 5 finer-defect groups in 5 files, implicit
  Row-centre species (Row without verticalAlignment defaults
  CenterVertically; shorter neighbours centre against
  wrapping-tall identity/safety/tile neighbour at font2.0):
  Approvals (chain chip scroll row wrapLabel chips unequal,
  caveat notices uncapped-by-accident), More (quick-action
  tile rows 3-across + 2+1 fallback, labels wrap unequal),
  NftMarketplace (market chip row, redirect chip row, listing
  grid rows; heading + partial-source disclosure
  uncapped-by-accident), Unlock (RecoveryPoint doorway disc
  vs recovery text; recovery + replace-warning safety texts
  uncapped-by-accident, gates untouched), ScamGate
  (GateBullet Row{} implicit-centre defeats Wave6 first-line
  bullet offset, bullet text uncapped-by-accident, safety
  copy/gate untouched) -- all top-aligned at fontScale>1.15
  (ScamGate bullet explicit Top), identity/money/notice/
  safety texts explicit MAX_VALUE uncapped; census whole main
  excl. home/frozen/autoroutes: unconditional CenterVertically
  now only HouseKit/Skeleton/DesignF4 shared home grammar
  (intentional exception, homepage frozen); intentional left
  HouseRow home 2, fitted maxLines=1 verbs/badge, step-downs,
  tile caps, keypad/QR no-ripple, Defense frozen, autoroutes,
  chip/tile internal centring; pins Wave41VisualTest 5,
  captures Wave41CaptureTest 9; sync 7/7 hash-verified
  the build machine (tar a2c4ace5...), compile/targeted Wave41+40/
  lint/assemble/install universal never arm64 all
  EXIT0/Success, universal 7fbbc0b5... (123M), test APK
  e784e188..., captures Wave41 9/9 pulled hash-verified (tgz
  c35bd642...) + judged connect3h/wave41/shots/
  contact-wave41.png (269faa92...), FATAL 0. 429 HARD STOP,
  NO LI.FI requests: non-LI.FI unit tally 3,522 failures=0
  errors=0 skipped=0 (expect total 3,534 / non-LI.FI 3,522
  stated first at start 05:44 IST), 12 tests excluded in 5
  LI.FI-network live classes (CrossExecutionLiveTest 1 +
  SwapForkLiveTest 1 + SwapQuoteLiveTest 1 + CrossSwapLiveTest
  2 + ExecutableAutoroutesLiveTest 7; last two reach LI.FI via
  CrossSwapQuotes.evm, 3-class exclusion insufficient), CLEAN
  non-LI.FI, clean full 3,534 rerun OWED after the limit.
  Supersedes wave40 tally 3,529 failures=3 LI.FI 429 NOT CLEAN
  and wave39 CLEAN 3,524 as history, never current claim.
  Limits: real Approvals/More/NftMarketplace/Unlock/ScamGate
  screens not fixture-able whole (VM state/scroll), species +
  pins prove those; fixture chip squeeze at 320/font2.0 (real
  horizontalScroll + wrapLabel), tile squeeze (real More 2+1
  reflow). VM disk 668M free at close, freed regenerable
  only. Homepage/frozen/strings untouched (Portfolio
  167c5ffe..., Defense 3b95b4d3..., HouseRow home default
  titleMaxLines=2 kept, Wave41 grep 0 autoroutes/frozen/res),
  no new strings, WAVE41_DONE, VM released.

- **Wave42 visual CLOSE (findings/wave42-visual.md, ledger 05:52
  start+claim / 05:53 local / 06:00 CLOSE IST 20 Dec,
  ~17.6h/18h):** 5 finer-defect groups in 5 files, same
  implicit Row-centre species; census method balanced-paren
  scan whole main excl. home/frozen/autoroutes/dapp/shared:
  implicit Row = AmountKeypad 2 (equal keys, leave),
  Collectibles 1, LearnLiveUi 3, NonEvm 1, Onboarding 5,
  Positions 3, Receive 1 (single chip, leave), Send 1,
  Settings 5. Changed: Collectibles (NFT grid row tiles
  name/collection wrap unequal, tile caps 2 kept),
  LearnLiveUi (source chip scroll row wrapLabel chips unequal;
  all-articles single-button rows left), Onboarding
  (word-cell grid rows, Back/Remind-me-later row, BackupPoint
  disc/text; word-cell + backup-point safety text
  uncapped-by-accident; progress/dots equal-height left),
  Settings (appearance tiles, RPC export/import, save/
  use-bundled, impact pills, app-icon tiles; system-follows
  disclosure uncapped-by-accident), Send (contact chip scroll
  row, contact identity wraps unequal, inner disc/name wave40
  top-aligned, contact name already explicit uncapped) -- all
  top-aligned at fontScale>1.15, identity/disclosure/safety
  texts explicit MAX_VALUE uncapped; intentional left HouseRow
  home 2, HouseKit/Skeleton/DesignF4 shared home grammar,
  fitted verbs, tile caps 2, keypad equal keys, single-child
  rows, progress/dots, Defense frozen, autoroutes/dapp, chip
  internal centring; pins Wave42VisualTest 5, captures
  Wave42CaptureTest 9; sync 7/7 hash-verified the build machine (tar
  a36125a0...), compile/targeted Wave42+41/lint/assemble/
  install universal never arm64 all EXIT0/Success, universal
  3ca1770d... (123M), test APK 756c172d..., captures Wave42
  9/9 pulled hash-verified (tgz 1a0a5abc...) + judged
  connect3h/wave42/shots/contact-wave42.png (0b00488a...),
  FATAL 0. 429 HARD STOP, NO LI.FI requests: non-LI.FI unit
  tally 3,527 failures=0 errors=0 skipped=0 (expect total
  3,539 / non-LI.FI 3,527 stated first at start 05:52 IST),
  same 12 tests / 5 LI.FI-network live classes excluded as
  wave41, CLEAN non-LI.FI, clean full 3,539 rerun OWED after
  the limit. Supersedes wave41 3,522/3,534, wave40 NOT CLEAN
  3,529 failures=3 and wave39 CLEAN 3,524 as history, never
  current claim. Limits: real Collectibles/Learn/Onboarding/
  Settings/Send screens not fixture-able whole (VM
  state/scroll), species + pins prove those; fixture chip/tile
  squeeze at 320/font2.0 (real horizontalScroll + wrapLabel /
  weight/fitted). VM disk 662M free at close, freed
  regenerable only. Homepage/frozen/strings untouched
  (Portfolio 167c5ffe..., Defense 3b95b4d3..., HouseRow home
  default titleMaxLines=2 kept, Wave42 grep 0 autoroutes/
  dapp/frozen/res), no new strings, WAVE42_DONE, VM released.

- **Skill conversion (round 36, 20 Dec night):** wave41 CLOSE
  non-LI.FI CLEAN 3,522/3,534 + wave42 CLOSE non-LI.FI CLEAN
  3,527/3,539 converted in sequence (mega intro round-36,
  finer catalogue wave41 + wave42, round-36 proof+owed
  register; census method balanced-paren implicit Row-centre,
  top-align fontScale>1.15, explicit MAX_VALUE uncapped
  identity/money/safety, shared home grammar exception
  HouseKit/Skeleton/DesignF4, LI.FI 429 exclusion 5 classes /
  12 tests; backend-ours/frontend-theirs framing preserved,
  ledger->skill conversion explicit, app shows only important
  details finer, everything else in guide/skill; owed clean full-unit rerun after the LI.FI rate limit clears (12 excluded LI.FI-network live tests; no LI.FI requests until then, 429 hard stop), OpenSea native-sheet reject leg, W11-1..3 proof on final tree, verify.sh on final tree incl. Wave15 secret-scan fixtures adjudication, final re-drive/matrix, pump recheck, phone verdict acceptance, Relay v2 sunset 23 Feb 2027 / v3 key, gas.zip estimate-only ack, STON.fi no mainnet broadcast proven, none closed by prose). Skill
  counts/sha in ledger round-36 entry, copies identical
  (custom-skills = .agents). Guide and TIMELINE counts in
  ledger round-36 entry. Version unbumped 0.10.36/code58; mega
  floor 06:27 IST 20 Dec (autoroutes floor 03:36 IST
  honoured/DONE), no early final. Re-count/re-hash at final.


- **Wave43 visual CLOSE (findings/wave43-visual.md, ledger 06:02
  start+claim / 06:03 local / VM 06:03-06:09 / 06:10 CLOSE IST
  20 Dec, ~17.7h/18h):** 5 finer-defect groups in 5 files;
  wave42 implicit-Row leftovers re-proven balanced-paren
  (AmountKeypad 2, NonEvm 1, Positions 3, Receive 1) and judged
  row by row -- intentional-centre census verdicts, not
  blanket fix. Changed: AmountKeypad (key rows INTENTIONAL,
  every key same keyHeight digit/dot/back, single-glyph label
  left; MoneyFigure figure/stacked + secondary figure +
  no-price disclosure money uncapped-by-accident -> explicit
  MAX_VALUE), NonEvm (Send/Receive quick-action Row
  implicit-centres unequal wrapped labels -> top-align at
  fontScale>1.15), Positions (coverage-chip + claim-rewards
  Rows single-child INTENTIONAL; Retry/Cancel pair genuine ->
  top-align large; claim-prepare + failed-staking error texts
  -> explicit MAX_VALUE), Receive (network-chip Row
  single-child INTENTIONAL, chip internal top-aligned wave40;
  account-line identity x2, enlarged-QR chain-symbol identity,
  valid-amount disclosure, derivation-path identity ->
  explicit MAX_VALUE), StepUpChallenge (own census, Text-no-
  maxLines safety species: dialog line, password-only line,
  password/fingerprint confirmed, error text -> explicit
  MAX_VALUE). Intentional left: equal keypad keys,
  single-child rows, HouseRow home default 2, shared grammar,
  fitted verbs, Defense frozen, autoroutes/dapp. Pins
  Wave43VisualTest 5, captures Wave43CaptureTest 9; sync 7/7
  hash-verified the build machine (base64 <=64KB chunks, tar
  1f143d44...), compile/targeted Wave43+42/lint/assemble/
  install universal never arm64 all EXIT0/Success, universal
  ae2b717e... (123M), test APK 591ad2d1..., captures Wave43
  9/9 pulled hash-verified (tgz d76641f7...) + judged
  connect3h/wave43/shots/contact-wave43.png (e858b721...),
  FATAL 0, emulator-5554 (-gpu off), disk 662M -> 656M free
  (regenerable wave42/wave41 APK dirs freed in vm-run only).
  429 HARD STOP, NO LI.FI requests: non-LI.FI unit tally 3,532
  failures=0 errors=0 skipped=0 (expect total 3,544 /
  non-LI.FI 3,532 stated first at start 06:02 IST; claim-line
  06:04 stamp corrected to 06:02 in findings), 12 tests / 5
  LI.FI-network live classes excluded (CrossExecution 1 +
  SwapFork 1 + SwapQuote 1 + CrossSwap 2 +
  ExecutableAutoroutes 7), CLEAN non-LI.FI, clean full 3,544
  rerun OWED final after the limit. Supersedes wave42
  3,527/3,539, wave41 3,522/3,534, wave40 NOT CLEAN 3,529
  failures=3 and wave39 CLEAN 3,524 as history, never current
  claim. Limits: real AmountKeypad/NonEvm/Positions/Receive/
  StepUpChallenge screens not fixture-able whole (VM state/
  scroll/dialog), species + pins prove those; fixture chip
  buttons squeeze tall at 320/font2.0 (real quick-actions
  weight(1f), retry fitted verbs), tile columns squeeze (real
  identity rows weighted/fitted); landscape below fold
  scrolls. Homepage/frozen/strings untouched (Portfolio
  167c5ffe..., Defense 3b95b4d3..., HouseRow home default
  titleMaxLines=2 kept, Wave43 grep 0 autoroutes/dapp/frozen/
  res), no new strings, version unbumped 0.10.36/58,
  WAVE43_DONE, VM released.

- **Skill conversion (round 37, 20 Dec night):** wave43 CLOSE
  non-LI.FI CLEAN 3,532/3,544 converted (mega intro round-37,
  finer catalogue wave43, round-37 proof+owed register;
  intentional-centre census verdicts -- equal keypad keys +
  single-child rows left, genuine unequal-wrap pairs top-align
  fontScale>1.15 -- Text-no-maxLines safety species, explicit
  MAX_VALUE uncapped money/identity/disclosure/error/safety,
  LI.FI 429 exclusion 5 classes / 12 tests; backend-ours/
  frontend-theirs framing preserved, ledger->skill conversion
  explicit, app shows only important details finer, everything
  else in guide/skill; owed unchanged: clean full-unit rerun after the LI.FI rate limit clears (12 excluded LI.FI-network live tests; no LI.FI requests until then, 429 hard stop), OpenSea native-sheet reject leg (connect approve only -> Buy Now -> reject native sign/tx, never buy), W11-1..3 proof on final tree, verify.sh on final tree incl. Wave15 secret-scan fixtures adjudication (stage0 PASS is not the gate), final-build every-section re-drive + single all-phones matrix + pump recheck, phone verdict (Nord CE3) = acceptance, Relay v2 sunset 23 Feb 2027 / v3 key strategy owner decision before retirement, gas.zip estimate-only ack (estimate never a minimum), STON.fi no mainnet broadcast proven,
  none closed by prose). Skill counts/sha in ledger round-37
  entry, copies identical (custom-skills = .agents). Guide and
  TIMELINE counts in ledger round-37 entry. Version unbumped
  0.10.36/code58; mega floor 06:27 IST 20 Dec (autoroutes
  floor 03:36 IST honoured/DONE), no early final.
  Re-count/re-hash at final.

- **Wave44 visual CLOSE (findings/wave44-visual.md, ledger 06:11
  start+claim/local, VM 06:12-06:17, 06:19 CLOSE IST 20 Dec):**
  Text-no-maxLines species continued from wave43, balanced-paren
  census excl home/frozen/autoroutes/dapp/wave43 files, 5
  finer-defect groups in 5 files, 29 explicit
  maxLines=Int.MAX_VALUE insertions on genuine safety/identity/
  money text uncapped-by-accident (AllowlistGate 3 first-payment
  heading/verdict/entered-name safety; AddressBlock 2 grouped +
  sheet address identity, Copy/Copied settle verbs intentional
  fitted-button left, crossfade pair must not move;
  PoisoningTakeover 5 annotated address identity/headline/body/
  full-different/compare expander; BatchSend 6 completeness
  verdict/recipients header/separate-transactions detail/
  recipient identity/fee money/finished verdict;
  ReplacementReview 13 speed/cancel headings+bodies, fee labels,
  message, cancelled verdict/body, tx-id label, winner-hash
  identity, reading line, error, fee hero already explicit
  wave20). Remaining census recorded, not churned, later waves:
  BrandMotion 3, FieldComposition 4, AppRoot 1,
  ScreenshotDetection 1, Accounts 5, Approvals 8,
  ChainDirectoryPicker 3, Collectibles ~21, Contacts 4,
  GlobalSearch 7, LearnLiveUi 5, More 2, NftMarketplace 7,
  Onboarding 11, RiskComponents 1, ScamGate 1, Scan 2, Send 10,
  Settings 46, SimulationCard 4, Unlock 2. Pins
  Wave44VisualTest 5, captures Wave44CaptureTest 9; sync 7/7
  hash-verified the build machine (base64 <=64KB chunks, tar
  384bdb70...), compile/targeted Wave44+43/lint/assemble/install
  universal never arm64 all EXIT0/Success, universal
  05793717... (123M), test APK 7974d734..., captures 9/9 pulled
  hash-verified (tgz 379d2cbc...) judged
  connect3h/wave44/shots/contact-wave44.png (51b1f2b5...)
  Nord+320/360/600/landscape light/dark/night font2.0: safety/
  identity/money text whole, no ellipsis clip, FATAL 0, disk
  651M free (regenerable wave43/wave42 APK dirs freed in vm-run
  only). 429 HARD STOP, NO LI.FI requests: non-LI.FI unit tally
  3,537 failures=0 errors=0 skipped=0 (expect total 3,549 /
  non-LI.FI 3,537 stated first at start 06:11 IST), 12 tests / 5
  LI.FI-network live classes excluded (CrossExecution 1 +
  SwapFork 1 + SwapQuote 1 + CrossSwap 2 +
  ExecutableAutoroutes 7), CLEAN non-LI.FI, clean full 3,549
  rerun OWED final after the limit. Supersedes wave43
  3,532/3,544, wave42 3,527/3,539, wave41 3,522/3,534, wave40
  NOT CLEAN 3,529 failures=3 and wave39 CLEAN 3,524 as history,
  never current claim. Limits: real Allowlist/Address/
  Poisoning/Batch/Replacement screens not fixture-able whole
  (VM state/scroll/dialog), species + pins prove those; fixture
  chip buttons squeeze tall at 320/font2.0, tile columns squeeze
  (real identity rows weighted/fitted/grouped), tall fixture
  rows push below-fold content (scroll). Homepage/frozen/strings
  untouched (Portfolio 167c5ffe..., Defense 3b95b4d3..., HouseRow
  home default titleMaxLines=2 kept, Wave44 grep 0
  autoroutes/dapp/frozen/res), no new strings, version unbumped
  0.10.36/58, WAVE44_DONE, VM released.

- **Skill conversion (round 38, 20 Dec night):** wave44 CLOSE
  non-LI.FI CLEAN 3,537/3,549 converted (finer catalogue wave44,
  round-38 proof+owed register; Text-no-maxLines safety species
  continued, 29 explicit MAX_VALUE uncapped safety/identity/
  money across AllowlistGate/AddressBlock/PoisoningTakeover/
  BatchSend/ReplacementReview, AddressBlock settle verbs
  intentional fitted left, remaining census recorded for later
  waves, LI.FI 429 exclusion 5 classes / 12 tests; backend-ours/
  frontend-theirs framing preserved, ledger->skill conversion
  explicit, app shows only important details finer, everything
  else in guide/skill; owed unchanged: clean full-unit rerun
  after the LI.FI rate limit clears (12 excluded LI.FI-network
  live tests; no LI.FI requests until then, 429 hard stop),
  OpenSea native-sheet reject leg (connect approve only -> Buy
  Now -> reject native sign/tx, never buy), W11-1..3 proof on
  final tree, verify.sh on final tree incl. Wave15 secret-scan
  fixtures adjudication (stage0 PASS is not the gate),
  final-build every-section re-drive + single all-phones matrix
  + pump recheck, phone verdict (Nord CE3) = acceptance, Relay
  v2 sunset 23 Feb 2027 / v3 key strategy owner decision before
  retirement, gas.zip estimate-only ack (estimate never a
  minimum), STON.fi no mainnet broadcast proven, none closed by
  prose). Skill counts/sha in ledger round-38 entry, copies
  identical (custom-skills = .agents). Guide and TIMELINE counts
  in ledger round-38 entry. Version unbumped 0.10.36/code58;
  mega floor 06:27 IST 20 Dec (autoroutes floor 03:36 IST
  honoured/DONE), no early final. Re-count/re-hash at final.

## Appendix — sources consulted for skill + guide (14 Dec 2026)

Chats read: main chat (newest pages; FLOP monitor traffic),
`bawa android wallet` (parent transcript incl. compacted summary of
1–10 Dec programmes), `Text Prompt` (prompts chat: UPSTREAM-DATA,
RECHECK, crash/UI, VM-restore, makeover prompts), `QnA for Muse`,
`Check VM status`. No separate "Redesign wallet UI" chat exists in
chat.list — that work lives in the bawa chat. Memory: `~/MEMORY.md`,
alignment synthesis, people index. Files: `AGENTS.md`, `SPEC.md`,
`DESIGN.md`, `design/DESIGN.md`, `design/screens.md` (via records),
`POINTERS.md`, `REQUIRED-SKILLS-AND-REPOS.md`, programme reports/
ledgers (deep-level, upstream-data, recheck, bugfix-ui, study,
makeover2–6 heads), `makeover5/REPORT.md`, `makeover6/LEDGER.md`,
`app/libs/PROVENANCE.md` + `ICON-PROVENANCE.md`,
`gradle/libs.versions.toml`, `apps/android/scripts/verify.sh`,
`version.properties`, and a full walk of `app/src` package layout.
Superseded decisions recorded in the skill: mascot-face logo →
drawn owl (then cream-keyline/safe-zone/monochrome fix, flat-bottom
crop pending redraw); QR restyle rejected → QR rebuilt with repo +
asset-logo centre; nav Positions → NFTs → Browser; Held/Zero
filters added → removed; three kits → one HouseKit; hand-slimmed
APK → AGP splits; "Muse builds UI, not GPT" → superseded for
an external model via the external-model route (GPT-6.2-Sol still reference-only);
WalletConnect in-app (projectId awaited) → removed 14 Dec 2026,
Browser link-only, optional re-add documented only.

- **0.9.8–0.10.15:** FINAL launch finish; skill deep review fixes (0.9.9); additional features removed entirely (0.10.0/code22, unit 2,594); DEEP TEST/RETEST8H/RETEST10H (0.10.1–0.10.6); continuation/thorough batches 1–9 (0.10.7/code29 → 0.10.15/code37, unit 2,969). Records: `final/`, `skill-test/`, `deeptest/`, `retest8h/`, `retest10h/`, `continuation/`; story: `TIMELINE.md`; index: `PROGRAMMES-INDEX.md`; lessons: skill §10.
- **Minor12h (18–19 Dec 2026, in progress):** 12-hour minor-mistakes programme, `minor12h/PLAN.md` + `LEDGER.md`; batches 1–11 shipped 0.10.24/code46 → 0.10.34/code56 (unit 3,201 batch 11), batch 12 fault/monkey/skill deepen; floor 10:20 IST 19 Dec, no final claim before floor; lessons in skill "Minor-mistakes 12h" section (1,954 lines, copies identical).
- **ClickTour expansion (20 Dec 2026, 0.10.38/code60):** click-everything
  live test + Bawa items 1-11. Additional features = Mini features
  only (`MiniFeaturesPolicy.kt`: mini_send_to_many/mini_news/
  mini_positions/mini_nfts, defaults ON, display/entry gating only;
  `AdditionalFeatures.kt` More row after About). Swap picker full-detent
  one chip row + count + selected check; pressed pill-only; NFT Owned/
  Listed default-tab policy; SendFeeLine gas pill primary; News
  continuous reader; Network search/Recent/customs-first; Approvals
  selector+picker; Accounts reversible watch + Remove=hide
  (`account_visible_indices`); Positions compact/hero. Clean unit
  3,573/0/0/0, verify GATE PASSED, captures 26/26, monkey 800 FATAL 0.
  Open: custom-network native asset missing from Send picker (Medium),
  Receive clipboard preview + Aerodrome identity owner calls. Record:
  `clicktour7h/REPORT.md`.
- **Minor-flaws (22 Dec 2026, 0.10.39/code61):** density Arm A; Swap
  From/To reference anatomy (no Buy), LI.FI cached all-chain catalogue
  + venue labelling + 6 evidenced Diamonds; Home strong pressed
  homepage-only; NFT names 3 lines; chain-loading hidden openly,
  Partial word/yellow removed EN+ES; News lazy+retention; custom-
  network Send picker fixed. Record: `minor15h/REPORT.md`.
- **Minor-flaws REDO (22–23 Dec 2026, 0.10.40/code62):** 0.10.39
  rejected invisible; redo from 0.10.38. Arm Bold density, Swap
  anatomy + honest Buy sheet, LI.FI chain-scoped catalogue with
  disk cache/prefetch/search-merge, SOL Jupiter trending + TON
  STON.fi popular (no TON free-text claim), News lazy, Home-only
  pressed, NFT fitted names, Partial badge deleted (>= + quiet
  line + Details, safety yellows kept). Unit 3,680. Record:
  `minor15h-redo/REPORT.md`.
- **Fix-all (23 Dec 2026, 0.10.41/code63):** bughunt6h
  clusters fixed in batches A–H + integration + close-out
  residuals (BH-004 non-EVM draft + SOL-swap takeover across
  lock, BH-002 XRP 0x-shape diagnosis at entry). Key
  structures: `ui/HomeTotalPolicy.kt` (one coverage-honesty
  decision; held complete total, `≥` + "Priced subtotal",
  per-account non-EVM leg cache), canonical PEPE/SHIB in
  `TokenRegistry` (116 entries; picker/search ranking never
  trusts venue verification flags; `mergeSearch` re-ranks
  combined), non-EVM intent threading
  (`NonEvmInitialMode`) + SOL/TON swap takeover, in-memory
  VM drafts only (keyed non-EVM draft, takeover keys,
  Back clears), Golden+ zoom scale (one step down from Arm
  Bold; `ActionPillHeight` decoupled; pitch 69.1dp model /
  69.3dp live; blind gate owed to Bawa's eye),
  `SwapSheets` extraction (SwapScreen dex register limit —
  split before growing it), verify.sh skip-guard (detekt
  absent = loud WARN, never silent pass) + detekt baseline
  `config/detekt/baseline.xml` (232 pre-existing IDs; new
  issues fail). Record: `fixall/REPORT.md` +
  `fixall/findings/`; lessons: skill fix-all entry.

## Anatomy package (0.10.42/code64, 23 Dec 2026)

visual6h verdict: 0.10.41 still zoomed (too big + uneven);
Arm2 tokens alone close 2/123 flaws. Anatomy package
(W7a §3, gate W7b G1-G15) in batches A (Home/nav/More/
pressed/hero/menu species), B (Swap usable default/flip/
chips 48dp reservation, News pitch/reader, quiet
narration), C (connect sheet pinned actions, Accounts
double-tap guard, offline total cache-preservation +
settled hold, SOL review gate, matrix rowColumns) +
integration wiring (Data-details `detailed=true`,
`HomeTotalPolicy.recordSettled`, `AdaptiveLayoutPolicy.
rowColumns` in `HomeAssetFigures`, uniform 3-line NFT
name box + collection slot, Send VH-202/203 reserved
diagnosis/secondary lines scaling with font). Key
structures: `ui/AdaptiveLayoutPolicy.kt` (rowColumns/
isShortHeight), `data/BalanceRefreshPolicy.kt` (evict
only on chain-answered evidence), `dapp/DappSheets.kt`
SheetLayout (evidence scrolls, actions pinned, 92% cap),
`ui/HomePolicy.kt` quiet `freshnessText` (detailed only
in Data details), Swap `claimsAllTokens` count honesty.
Record: `anatomyfix/REPORT.md` + `anatomyfix/findings/`;
lessons: skill anatomy entry (7).

## Anatomy + spec 0.10.43 (23 Dec 2026)
≥ removed from all price figures (HomeTotalPolicy/BatchGPolicy/CoverageHonestyPolicy/ManageWalletPolicy prefixes empty; caption+Details carry incompleteness). HouseOutlinedField+SendFieldLabel (FieldComposition.kt) power smooth Send EVM + 13 non-EVM forms (SendFormTitle/SendRecipientField/SendAmountField in NonEvm.kt); keypad-on-tap Send+Swap; Swap rest centres guarded; NonEvm token page CELO order via TokenMarketPart PRICE_CHART/DETAILS; News VerticalPager reels + NewsReelsPolicy key points + LearnFeed summary cap 900. Tests AnatomySpecTest (6); tally 3858.
