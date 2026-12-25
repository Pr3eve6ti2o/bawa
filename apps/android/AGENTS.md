# apps/android — agent notes

Package-local rules for the Bawa Android wallet (`com.bawa.wallet`).
Repo-wide rules live in the root `AGENTS.md`; the canonical Android
build skill is `.agents/skills/perfect-android-wallet/SKILL.md` at the
repo root — read it before touching screens or safety surfaces.
Governing docs in this folder: `README.md` (state/stack/build),
`ARCHITECTURE.md`, `CODEBASE-GUIDE.md` (full map), `DESIGN.md`.

## Laws

<!-- vale off -->
Easy to understand + easy to use = convenient. Damn good looking.
<!-- vale on -->
Main task ≤3 taps: open → balance at a glance → send/receive.
Pretty-but-wordy = FAIL. Crash = FAIL.

## Hard rules

One screen = one job = one primary action in thumb reach. Buttons
1–3 words, headings ≤5 words, ~20 words/screen on ordinary screens, no
paragraphs/intros/taglines. Icons/numbers/colour preferred; ambiguous
icons labelled. ≤5 nav items. Targets ≥48dp, body ≥16sp, contrast
≥4.5:1. Loading/empty/error = one line + next step. Tokens only
(Theme.kt), one icon set, no emoji icons, no invented copy/features.
Title-only rows. Additional features ONLY as Mini features (on/off,
defaults ON); all other extras stay removed. More is a plain normal
menu. Core or nothing. Safety/signing warnings stay intact.

## Safety invariant

No gate/warning/protection weakened. No embedded keys. No backend.
Seed never leaves device. Frozen four byte-identical (`scripts/verify.sh`
stage 0; re-pin only deliberately, with the reason recorded). Zero GPL
code; no upstream brand or endpoint — the one exception is the legal
MIT attribution for imported upstream chain data (in-app Licences
screen, `app/src/main/assets/licences/`, repo-root
`THIRD-PARTY-NOTICES`), which must not be deleted. Drawn wallet icon;
Receive QR centre = selected asset logo, decode-proven.

## Toolchain and gates

JDK 17; Android SDK platform 36 + build-tools 36.0.0 via
`ANDROID_HOME` (or uncommitted `local.properties`). AGP 8.9.3, Kotlin
2.0.21, Gradle wrapper 8.11.1, compile/target SDK 36, minSdk 26.

- `./gradlew :app:testDebugUnitTest` — 3,858 `@Test` (state the tally
  before the run, hit it exactly).
- `./gradlew :app:lintDebug` — baseline checked in, `abortOnError`.
- `./gradlew :app:assembleDebug` — arm64 split + universal APK, signed
  with the pinned debug identity (`keystore/bawa-debug.keystore`,
  public debug convention; release keystore is owner-held, unsigned
  release by design).
- `bash scripts/verify.sh` — the full delivery gate (source guards,
  secret scan with self-test, unit, lint, assemble, certificate
  attestation). No delivery without it.
- androidTest (398 files, 1,358 `@Test`) needs a device/emulator;
  a unit pass is not device proof.

## Working rules

- This tree is part of the Bawa git repo; branch, commit and push by
  the repo rules in the root `AGENTS.md`. Ledgers in docs are history,
  not a substitute for git.
- Large monoliths (`ui/WalletViewModel.kt`, `ui/screens/Portfolio.kt`,
  `nonevm/NonEvm.kt`, `swap/Swap.kt`): scripted edits + compile, never
  hand rewrites. Rename sweeps must reach grep 0 for the old name.
- Version lives in `version.properties` only; bump code+name together,
  never reuse a versionCode.
- Honest counts: Android chain/test/screen counts are this app's own;
  never borrow the web wallet's 95-chain registry figures.
- Debugging: root cause before fixes, one hypothesis one change,
  guard/test so it cannot return, no try/catch band-aids hiding
  failures. Evidence before claims — fresh command output and counts,
  no "should pass".
