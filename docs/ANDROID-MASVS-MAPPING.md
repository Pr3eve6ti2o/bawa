# Android MASVS mapping (B73)

How the Android app maps to the OWASP MASVS control groups,
what enforces each control in this tree, and what is still
open. This is a builder reference, not a certification
claim: dynamic analysis on a device and a MobSF server scan
of a release APK remain manual steps, and the rows below say
so where that is the case.

Static scanning in CI: the manual security-audit workflow
(`.github/workflows/security-audit.yml`) runs mobsfscan over
`apps/android` alongside the other pinned scanners, plus
`scripts/check-android-allowlist.mjs`, which fails when the
manifest declares a permission outside the allow-list or a
catalogue module outside the dependency allow-list. Making
the workflow blocking or scheduled stays an owner decision
recorded in that file.

First mobsfscan run (1.2.0, 2026-12-26): 7 findings. Six
are INFO absence notes (certificate transparency,
screenshot prevention, root detection, SafetyNet, SSL
pinning, tapjacking) — pinning and screenshot detection
exist but in forms the rules do not recognise, and the rest
are the recorded no-claim rows below. One is an ERROR,
`android_task_hijacking2` (StrandHogg 2.0) against the
manifest: a false positive at targetSdk 36 with no
taskAffinity declared; the rule keys on the exported
singleTop launcher activity. The workflow step therefore
runs with `--no-fail` and prints findings for review;
removing it belongs with the blocking-scans decision.

## MASVS-STORAGE

- The vault is encrypted at rest (AES-GCM-256, PBKDF2 600k);
  the password is optional and the key is memory-only, so a
  reload or process death re-locks.
- WebView storage for the dApp browser is cleared on lock;
  file and content access and mixed content are off.
- Settle notifications carry the chain name only — no amount
  or address on the lock screen.
- Open: no claim is made about clipboard hygiene for copied
  addresses beyond the platform default.

## MASVS-CRYPTO

- Derivation and signing use the pinned Wallet Core AAR
  (4.8.4, provenance in `apps/android/app/libs/PROVENANCE.md`);
  the web/Android version skew is recorded and
  differential-tested per `docs/SUPPLY-CHAIN.md` (B48).
- Decode-before-sign guards refuse malformed amounts, gas
  caps, expiries and inputs per family before any key is
  derived (B25; `NonEvmSigner.kt` and its guard tests).
- Randomness for new phrases comes from the platform CSPRNG
  through Wallet Core; no home-grown cipher or KDF is used.

## MASVS-AUTH

- Unlock is password-based with an optional auto-lock
  (Security Password switch, default off, 5-minute idle).
  The default-off choice is a recorded product decision,
  not an oversight; a builder who wants MASVS-AUTH-2 style
  re-authentication turns it on.
- dApp signing requests pass an approval sheet with queue,
  timeout, cooldown and step-up checks; `eth_sign` and
  `wallet_sendCalls` are refused by method policy.

## MASVS-NETWORK

- Certificate pinning covers the Base and Arbitrum RPC
  endpoints (pins reviewed 25 Mar 2027, fail-open after so a
  stale pin cannot brick the app).
- The dApp browser is opt-in (Discover and NFT-buy entry
  points only), https and public hosts only, with phishing
  checks, SSL-error cancellation and a per-document token
  for the injected provider.
- Open: pinning covers two endpoints, not every RPC the app
  can be configured with; custom networks are user-supplied
  and unpinned by design.

## MASVS-PLATFORM

- Exported components are limited to the main activity, its
  launcher aliases and a DUMP-gated profile receiver; the
  FileProvider is not exported and grants per-URI access.
- Five permissions are declared (INTERNET, VIBRATE, CAMERA,
  POST_NOTIFICATIONS, DETECT_SCREEN_CAPTURE), each
  allow-listed by `scripts/check-android-allowlist.mjs`.
- Release builds minify and shrink; lint runs with a
  baseline and abortOnError, and detekt runs in the build.

## MASVS-CODE

- Dependency locking is on (`apps/android/app/gradle.lockfile`),
  the version catalogue is allow-listed, and Gradle
  verification metadata (SHA-256) is committed and enforced
  by the build (B48; regeneration recipe in
  `docs/SUPPLY-CHAIN.md`).
- Unit tests cover derivation vectors shared with the web
  app, so a platform divergence fails qualification.

## MASVS-RESILIENCE

- No root, emulator or tamper detection is claimed. A
  self-custodial wallet that refuses to run on a modified
  device locks the owner out of their own keys; resilience
  here means the vault encryption and re-lock behaviour
  above, not anti-tamper checks.
- Open: reproducible-build verification of the release APK
  and a MobSF dynamic run on a device are manual release
  steps, not CI gates.
