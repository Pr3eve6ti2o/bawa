# apps/android — agent notes

Package-local rules for the Android wallet. Repo-wide rules live in the
root `AGENTS.md`; the docs system lives in `docs/DOCUMENTATION.md`.
The full how-to is `docs/android-wallet/ANDROID-GUIDE.md`.

## Toolchain

- JDK 17 (OpenJDK 17.0.21.1), Android SDK at `/home/boxd/Android/Sdk`
  (platforms `android-34` + `android-35`, build-tools 34.0.0 + 35.0.0,
  cmake 3.22.1, ndk 27.2.12479018). AGP 8.2.2, compileSdk 35.
- The build needs `ANDROID_HOME=/home/boxd/Android/Sdk` in the shell
  (or `sdk.dir` in `local.properties`) — without it Gradle fails with
  "SDK location not found".
- `./gradlew testDebugUnitTest` — unit tests (381 `@Test` annotations
  at the tip, counted first-hand 2026-12-03 on the merged fix-audit-3 tree — 354 app + 27 core across 32 files; was 321 at the fix-audit-3 merge, fix-audit-3 Lane C — 306 app + 15 core across 28 files; was 318 at `0a1963f2`, re-counted and re-executed 2026-12-02, fix-audit-2 Lane A — 303 app + 15 core, testDebugUnitTest 318/318 + testReleaseUnitTest 318/318, 0 failures; 295 at `41091d58`; 175 at `75429bb9`; 148 pass, 0 fail at the Step 6 gates).
  `./gradlew assembleDebug` — debug APK.

## State (recorded at `75429bb9`, 2026-11-29, updated to 2026-12-03)

- Steps 3–6 are DONE: Step 3 data layer over the Step 1 JSON export
  (87 chains, 174 RPCs, 4 testnets, 22 tokens); Step 4 Trust Wallet
  Core 4.8.4 AAR built from source + `:core` wired in
  (`ENGINE_BINDING_AVAILABLE` is `true`); Step 5 live prices /
  balances / history + QR scanner; Step 6 UI wired to live data.
  Record: `docs/DECISIONS.md` §70.
- On-device run 2026-12-01 (Lane 1C, emulator p1c API 35):
  fixture gate PASSED (ETH index-0 derived = published fixture
  0xA3Dcd899C0f3832DFDFed9479a9d828c6A4EB2A7), camera check ran
  (CameraX OPEN, Preview + ImageAnalysis attached), Step 6 APK
  installed + launched. Still never run: recovery rehearsal.
- Sending is not implemented. SPL/Jetton balances are live since
  2026-12-01 (Lane 1C: ATA PDA + TonAPI; 267 tests passed at that
  snapshot — 381 re-counted 2026-12-03 on the merged fix-audit-3 tree, see Toolchain
  above, which is the current count). History
  covers only the keyless-indexer chains; TON lookup by hash is live
  via TonAPI.

## Rules

- Never hand-edit a file under `app/src/main/assets/` — regenerate
  the bundled copies (`node apps/web/scripts/generate-android-registry.mjs`).
- Never commit a real mnemonic, private key or production xpub.
- Android doc changes update `apps/android/README.md`,
  `apps/android/DATA-LAYER.md` or the ANDROID-GUIDE in the same change
  (`docs:affected`).
