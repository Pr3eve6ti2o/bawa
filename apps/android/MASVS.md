# Android release hardening and MASVS mapping (B73)

How the Android wallet maps to the OWASP MASVS categories,
and the release checks a builder runs before shipping. The
permission and dependency allow-lists are enforced by
`scripts/check-android-allowlist.mjs` in the security-audit
workflow: a new permission or dependency group fails until it
is added there with a reason.

## Permission allow-list

INTERNET (chain data), CAMERA (QR scanning),
POST_NOTIFICATIONS (payment-settled notices, generic text
only), VIBRATE (haptics) and DETECT_SCREEN_CAPTURE (sensitive
screen warning). Nothing else. Exported components stay at
the launcher activity, its aliases and the system-gated
profile receiver; the file provider is not exported and
grants are per-intent.

## MASVS mapping

- **MASVS-STORAGE** — seed material lives in the encrypted
  vault; the dApp permission store holds origins, addresses
  and grant times only, and permissions expire after 30 days
  with a connected-sites revoke list (AQ01).
- **MASVS-CRYPTO** — derivation and signing run through the
  pinned Wallet Core AAR (see `TWC-AAR.md`); keys are wiped
  after use and never leave the signing funnel.
- **MASVS-AUTH** — unlock, step-up confirmation for signing
  and watch-only refusal gate every approval sheet.
- **MASVS-NETWORK** — HTTPS only for the dApp browser with
  public-host and phishing checks, SSL errors cancel the
  load, file/content access and mixed content are off, and
  certificate pins are enforced for the pinned RPC hosts.
- **MASVS-PLATFORM** — the dApp bridge exposes a fixed
  method policy (no `eth_sign`, no `wallet_sendCalls`),
  per-document tokens, approval queue with timeout and
  cooldown, bounded read passthrough with per-origin quota,
  and chain switching only for connected sites.
- **MASVS-CODE** — release builds minify and shrink, lint
  runs with a baseline and abort-on-error, detekt checks the
  Kotlin sources, and Gradle dependency locking pins the
  resolved graph (`app/gradle.lockfile`).
- **MASVS-RESILIENCE** — release signing, debuggable off in
  release, and the manifest-merge result reviewed for
  exported components before each release.

## Release checklist additions

1. Run `node scripts/check-android-allowlist.mjs` and the
   unit suite; confirm the merged manifest's exported set
   matches the allow-list note above.
2. Run a MobSF static scan (MASTG test cases for storage,
   network and platform interaction) against the release
   APK and triage findings before publishing; record the
   report with the release artefacts. Wiring MobSF into CI
   as a blocking gate is a follow-up once the first reports
   are triaged, matching the manual-first pattern of the
   security-audit workflow.
3. Confirm log output carries no addresses, amounts or
   origins in release builds, and that settle notifications
   stay generic (chain name only).
