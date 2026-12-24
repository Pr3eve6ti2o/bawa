# Bawa Android data layer (Step 3)

Step 3 of the Android programme (PROGRAMME.md in the sandbox workspace):
chain registry, RPCs, token lists, prices, icons, balances, history —
wired from the Step 1 JSON export. Hands-on, 0 Sol calls.

> **The bundled registry copy is stale (checked 2026-12-24).** The app
> reads `app/src/main/assets/registry/`, generated 2026-12-03
> (sourceCommit `c4302cc1`): 87 chains, 4 testnets, 174 RPC endpoints,
> 22 tokens. The canonical export at `registry/` was regenerated
> 2026-12-17 (sourceCommit `19dbdd77`): 95 chains, 56 testnets, 191 RPC
> endpoints, 23 tokens. So the Android starter does not list the 8
> chains added 2026-12-09, 52 of the testnets, or the newest token,
> and 8 chain logos are missing with them. Every 87-chain count in
> this file describes the bundled copy the app actually ships, not
> the current web registry. Refreshing the copy is the procedure
> under "Regenerating the bundled copies" below; it changes bundled
> data and needs the Android unit tests re-run, so it is not done by
> a docs change.

## What was built

- `app/src/main/java/com/bawa/wallet/data/`
  - `RegistryModels.kt` — `@Serializable` models mirroring the export
    schema (`registry/schemas/*.schema.json`). Nullability was measured
    from the export, not guessed.
  - `ChainRegistry.kt` — loads `chains.json`: 87 mainnet chains, 4
    testnets, 174 live-verified RPC endpoints. Lookups by chain id,
    explorer transaction URLs from the recorded patterns.
  - `TokenRepository.kt` — loads `tokens.json`: 22 curated tokens on
    10 chains, keyed by contract address.
  - `BalanceRepository.kt` / `HistoryRepository.kt` — the contracts
    Step 5 implemented (`LiveBalanceRepository.kt`,
    `LiveHistoryRepository.kt`, Lane B `66f1708`), plus the honest
    Step 3 implementations (`NoProvider*`): without a provider the
    only answer is `Unavailable`, never $0.00 and never an invented
    transaction.
  - `ChainIconResolver.kt` / `TokenIconResolver.kt` — chain id /
    symbol to bundled logo asset, transcribed from the web wallet's
    `CHAIN_LOGOS` / `TOKEN_LOGOS` (`apps/web/src/screens/token-logo.tsx`).
    Unmapped ids return null so the UI falls back to the letter disc.
- `app/src/main/assets/registry/` — verbatim copies of
  `registry/chains.json` + `tokens.json` (sourceCommit c4302cc1,
  sourceDirty false). The app reads these at runtime.
- `app/src/main/assets/icons/chains/` (87 .webp) +
  `icons/tokens/` (8 .webp) — verbatim copies of the web's canonical
  logos (`apps/web/src/assets/chains|tokens/*.webp`). Provenance is
  mixed, not all Trust Wallet Assets MIT: 28 of the web chain logos
  come from DefiLlama chain icons, CoinGecko coin images and the
  Tatum chain-logo CDN, with no licence basis on record for those
  marks and the logo provenance audit still open — see
  `apps/web/README.md` "Chain logos" / "Token logos", the
  `token-logo.tsx` header and `THIRD-PARTY-NOTICES`. Do not describe
  the logo set as MIT-licensed or licensing as fully handled.
- `WalletViewModel` takes the two repositories (optional — existing
  tests still construct it with no arguments) and exposes the chains
  and testnets as state. `MainActivity` builds them from the app
  assets; a failed load falls back to an empty registry, never a crash.
- `NetworkSelectionScreen` lists all 87 mainnet chains + 4 testnets
  from the registry (logo, name, symbol, RPC count). The hardcoded
  3-testnet list and the "mainnet out of scope" cards are gone —
  mainnet is the programme default (owner-approved "all", 2026-11-27).
- Asset rows and the Popular chains strip show the real logo and the
  registry network label ("Mainnet") instead of the hardcoded testnet
  names. Balances, prices and history read live from Step 5 (see below) —
  before Step 5 they honestly read "unavailable".
- `AndroidManifest.xml` declares `INTERNET` for the Step 5 network
  stack. The app made no network calls in Step 3; it does now (Step 5).

## What is NOT done (later steps)

- Live prices, balances, history — Step 5 DONE 2026-11-28 (Lane A `5934887` prices via CoinGecko / DexScreener / TonAPI / CoinLore / Coinbase; Lane B `66f1708` balances + history; merged `dc97f6b`) and wired into the UI in Step 6 DONE 2026-11-28 (`f0a85aa`, merged `5d0bdc0`); 148 unit tests pass (Step 6 gates). 175 `@Test` annotations counted at `75429bb9` (re-counted 2026-11-29, bug-hunt fix-phase Lane D (docs) — the 27 added since Step 6 are the bug-hunt fix-phase Lane C Android fixes, merged `ebc9758f`; the executed passing count at this tip was not re-run here). History covers only the keyless-indexer chains. SPL/Jetton balances + TON lookup by hash — DONE 2026-12-01 (Bawa 12h Deep Verification, Phase 1 Lane 1C, branch `p1c-android`): SPL via `getAccountInfo` on the pure-PDA derived ATA, Jetton via TonAPI (404 → exact zero), TON lookup via TonAPI `/v2/blockchain/transactions/{hash}`; 267 unit tests pass (245 baseline at `843f0948` + 22 new), 0 failures, `./gradlew assembleDebug` BUILD SUCCESSFUL. Update 2026-12-01, Phase 4 Lane 4C: 295 unit tests pass, 0 failures. Update 2026-12-02, fix-audit-2 Lane A: 318 unit tests pass, 0 failures (303 app + 15 core, testDebugUnitTest 318/318 + testReleaseUnitTest 318/318, main `0a1963f2`).
- On-device derivation (Trust Wallet Core AAR) — Step 4 DONE 2026-11-28 (f9f312b): the 4.8.4 AAR is built and wired into :core; `CoreAddressDeriver` is wired into the UI in Step 6 (`f0a85aa`); the on-device fixture gate passed on emulator p1c (API 35) in the Phase 1 verification (2026-12-01).
- QR scanner — Step 5 DONE 2026-11-28 (Lane C `78d5475`, CameraX + error-correction M); the on-device camera check ran on emulator p1c (API 35) in the Phase 1 verification (2026-12-01). UI wiring to real data throughout — Step 6 DONE 2026-11-28 (`f0a85aa`, merged `5d0bdc0`).

## Regenerating the bundled copies

Never hand-edit a file under `app/src/main/assets/`. After the web
export is regenerated (`node apps/web/scripts/generate-android-registry.mjs`,
which rewrites `registry/chains.json` + `tokens.json`):

```sh
cp registry/chains.json registry/tokens.json apps/android/app/src/main/assets/registry/
cp apps/web/src/assets/chains/*.webp apps/android/app/src/main/assets/icons/chains/
cp apps/web/src/assets/tokens/*.webp apps/android/app/src/main/assets/icons/tokens/
cd apps/android && ./gradlew testDebugUnitTest   # drift test fails if a copy drifted
```

## Gates (2026-11-28, loud-stone, Node n/a — Gradle/JDK 17)

- `./gradlew assembleDebug` BUILD SUCCESSFUL
- `./gradlew testDebugUnitTest` — new data-layer tests (counts below)
  - all pre-existing tests pass
- Registry counts verified: 87 chains, 4 testnets, 174 RPC endpoints,
  22 tokens on 10 chains, 87 chain logos, 8 token logos.

## Counts

- New Kotlin files: 7 (`data/`) + 1 composable addition
- New unit-test files: 5
- Bundled assets: 2 JSON + 95 .webp
