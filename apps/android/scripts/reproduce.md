# Reproducible builds (IMPORTEDB8 A9)

The deliverable APK is expected to be byte-identical across
clean rebuilds of the same tree. This was first observed in
DEEP-LEVEL Job 1/5; `apps/android/scripts/reproduce-compare.sh` makes it
a check instead of a memory.

## The check

```bash
scripts/reproduce-compare.sh
```

Builds `:app:assembleDebug` from clean twice and compares
the arm64 deliverable's SHA-256 and size. Exit 0 means both
builds are byte-identical; exit 1 prints both hashes —
investigate before delivering.

## What makes it reproducible here

- One pinned signing keystore (`keystore/bawa-debug.keystore`,
  certificate SHA-256 `6a4801327f4d2a17a2fdf628da9b114621d786d7ec959cd298ad73b39fc70329…`, attested by `apps/android/scripts/verify.sh`)
  — no per-machine debug key.
- AGP ABI splits produce the deliverable; the hand-slim
  recipe that recompressed `resources.arsc` was retired in
  DEEP-LEVEL Job 1 (it broke installs and reproducibility
  alike).
- No build-time timestamps, random seeds or machine paths
  are embedded by the app's own code or resources; the
  version catalogue pins every dependency version.
- The WalletCore AAR is built from source and SHA-256
  pinned (B01–B12 record), so the native library does not
  drift between machines.

## Limits, stated plainly

- Reproducibility is proven for the debug deliverable on
  the same toolchain (Gradle 8.9 / JDK 17 / the pinned SDK).
  A different AGP or JDK may legitimately produce different
  bytes; the compare script catches drift, it does not
  promise cross-toolchain identity.
- The release build is Bawa's to sign (he holds the
  release keystore); this check covers the debug
  deliverable this programme ships.
