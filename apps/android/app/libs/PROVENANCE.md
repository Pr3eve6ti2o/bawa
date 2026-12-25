# WalletCore binary provenance

Trust Wallet Core does not publish its Android AAR to Maven Central
(verified 1 Dec 2026: no `com.trustwallet` group exists there). The binaries
in this folder are the built-from-source 4.8.4 artefacts committed in the
audited Bawa repository (starter-era path `apps/android/core/libs/`,
removed in the 2026-12-24 merge; the binaries now live here in
`apps/android/app/libs/`).

SHA-256 (verify before release builds; B12 gate):
- `wallet-core-4.8.4.aar` — 0a231bfe938c63d79cefe9e65e82819f5f04e785c7ecec7c9044d2f307ee055b
- `wallet-core-proto-4.8.4.jar` — 0c3c00d142885cfeae216d5b6b7002e1c564c982c73093e3b083c8095e0c7df3

Contents verified 1 Dec 2026: JNI classes (HDWallet, DerivationPath,
AnyAddress, Mnemonic, …) and native libraries for arm64-v8a, armeabi-v7a,
x86, x86_64.

Known limitation: this trusts the bawa author's source build. The engine's
*behaviour* is pinned by differential tests (bip-utils + ethers.js vectors,
B03), which a tampered binary would be very likely to fail on-device
(KeyEngineInstrumentedTest). Building the AAR from Trust Wallet source
ourselves remains a B12 hardening option.
