# ADR-0001: Pin `@trustwallet/wallet-core` exactly (current web pin 4.11.1)

> Current state (2026-12-26): the web app pins `@trustwallet/wallet-core`
> 4.11.1 exactly in `apps/web/package.json`; the Android AAR is 4.8.4
> (see `apps/android/app/libs/PROVENANCE.md`). The 4.9.3 decision below
> is the historical record; amendments at the end of this file carry
> the pin forward. A builder reads the manifest for the live pin and
> this ADR for the exact-pin rule.

- **Status:** Accepted
- **Date:** 2026-11-10 (reviewed 2026-11-13)
- **Deciders:** Repository owner and the wallet-core review lane

## Context

Bawa is a self-custodial multi-chain wallet. Its signing, key derivation,
and address generation all run through Trust Wallet's Wallet Core library
(`@trustwallet/wallet-core`), a WebAssembly (WASM) module that wraps the
native Wallet Core C++ code. That makes the exact Wallet Core version a
recovery-critical choice: a different version could derive different
addresses from the same seed phrase, and a user who restores a wallet
against a different version could see different addresses and believe
their funds are gone.

The version under review was 4.9.3. Two facts shaped the decision. First,
the WASM binary shipped with 4.9.3 had already been verified hands-on: the
file is 10,422,325 bytes, and its SHA-256 hash is
`13a18a380202879c6877bccd38621e1af58f65b923dbe4d438dbffdd32c77217`, matching the
published release. The npm tarball's sha512 is
`sha512-u3qRg55bmjWATkNaUWfL08WAYZBEHRwlugLUXTWtzaLBWk6ztPn/1rqmtb/NeTI+LcKoS5RO5r4Xej2J0uyUbA==`,
so a later install can be checked against the same values. (Both values are
also pinned in code: the WASM hash in
`apps/web/scripts/wasm-integrity.mjs` and the tarball integrity in
`scripts/check-lockfiles.mjs`; the pin gate
`scripts/check-pinned-dependencies.js` requires this ADR to record them
literally.) Second, a known
vulnerability, CVE-2023-31290, had been reported against Wallet Core. The
review checked whether 4.9.3 was affected and found it was not: the
vulnerable code path is absent from this version.

The review's verdict, however, was HOLD — not because of the version
itself, but because the upgrade path needed an owner decision first. The
owner then ordered the upgrade on 2026-11-13, and the pin was accepted.

## Decision

Pin `@trustwallet/wallet-core` at exactly version 4.9.3. The version is
pinned exactly (not a range, not a caret), so no install can silently pick
up a newer release. The pinned WASM binary is the one whose size
(10,422,325 bytes) and SHA-256 hash were verified above.

## Options considered

- **Pin 4.9.3 exactly (chosen).** Gives every install the same verified
 binary, so derivation and addresses are reproducible. The cost is that
 security fixes in later releases are not picked up automatically; each
 upgrade becomes a deliberate, reviewed step.
- **Allow a version range (for example `^4.9.3`).** Rejected. A range
 would let a fresh install pull an unverified newer release, breaking the
 guarantee that every install derives the same addresses from the same
 seed.
- **Stay on the older version that preceded 4.9.3.** Rejected. The older
 version was not the one the review had verified, and the owner had
 ordered the upgrade to 4.9.3.

## Consequences

- Every install of the web wallet uses the same Wallet Core 4.9.3 WASM
 binary, so address derivation is reproducible across machines and over
 time.
- Upgrading Wallet Core is a deliberate act: it needs a new review, a new
 verification of the WASM size and hash, and a new ADR or amendment
 recording the change. No upgrade happens by accident through a lockfile
 refresh.
- CVE-2023-31290 does not affect the pinned version, as verified in the
 review. Any future CVE against Wallet Core must be checked against the
 pinned version before it is dismissed.
- The prebuild step that copies the WASM binary into the web bundle must
 keep serving the 4.9.3 binary with the 4.9.3 glue code. (A later incident
 showed what happens when it does not: the `.npmrc` setting
 `ignore-scripts=true` disabled the prebuild hook, and a 4.8.4 WASM binary
 was served with 4.9.3 glue. The fix was to run the copy step explicitly
 in the build; see the repository history for the full record.)

## Related records

- The WASM copy step and its fix are recorded in the repository's build
 history (commit `0759a81` and the surrounding notes).
- The wallet's derivation and address behaviour against this version is
 verified by the test suites in `apps/web/src/wallet/` and by the
 verification reports in `docs/archive/web-verification-2026-11-20/`.

## Recorded split: tools 4.10.0, web 4.9.3 (2026-12-12)

Dependabot #9 was applied tools-only (DECISIONS section 100):
`tools/hdwallet-gen` pins `@trustwallet/wallet-core` 4.10.0 with
tarball integrity
`sha512-W4WYtm4UtZzktTWhHRUF/YbDQAXey05UNb9EO0p7GTSd880tc43X4A4WCUQWRJYf2VNi2l2SD68tGJXSSiHW0Q==`.
The web app stays on 4.9.3 with the WASM hash and integrity
recorded above; a web 4.10.0 bump is a separate qualification
batch (wasm copy, signing/Tezos tests, bundle and live proof).
`scripts/check-lockfiles.mjs` and
`scripts/check-pinned-dependencies.js` pin each tree to its own
version and integrity, so a lone bump of either fails until the
split is re-decided.

## Web adoption of 4.10.0 (2026-12-13)

The split above is closed: the web app now pins
`@trustwallet/wallet-core` 4.10.0, the same version and tarball
integrity as tools. The published 4.10.0 tarball contains
`dist/lib/wallet-core.wasm` (10,420,776 bytes) with SHA-256
`49740a844944c690eb963ffeb7f43fb6284df9b5eefd78530800f77fa8464e63`,
recorded in `apps/web/scripts/wasm-integrity.mjs`
(`EXPECTED_WALLET_CORE_VERSION = '4.10.0'`). Adoption needed
deliberate nullable handling: 4.10.0 types return nullable
wallet/key/signature values, unwrapped by `requireWalletCore`
(`apps/web/src/wallet/core.ts`) which throws rather than
substituting a default. Android AAR remains 4.8.4, untouched.

## Bump to 4.10.1 (2026-12-16)

Web and tools both pin `@trustwallet/wallet-core` 4.10.1
(qualified and landed together in
launch-loop iteration 29: type check, full unit suite, E2E and
live proof recorded in DECISIONS section 178). Tarball
integrity `sha512-/7We2kd/Zv3OS7/ujlRy3aNx8yIzNJpi4d/UIEbzXDIEd/mnLEGtdJDI5UQautl6A5Vu+Y+dleeYytxilYAKgw==`.
The published 4.10.1 tarball contains
`dist/lib/wallet-core.wasm` (10,445,300 bytes) with SHA-256
`9855895c45754407994116752f41dd9de4ee9635d5fb95cba3faac77ae419836`,
recorded in `apps/web/scripts/wasm-integrity.mjs`
(`EXPECTED_WALLET_CORE_VERSION = '4.10.1'`). Android AAR
remains 4.8.4, untouched.

## Bump to 4.11.1 (2026-12-16)

Web and tools both pin `@trustwallet/wallet-core` 4.11.1
(Dependabot PRs #29 and #25, qualified in a scratch worktree
in launch-loop iteration 31 and landed in iteration 32:
type check, full unit suite, E2E and live proof recorded in
DECISIONS section 182). Tarball integrity
`sha512-nAjrTZQASbS5EUyZ8cd9iedJUzHJ7LC46PhfYMiiKBk4d0fiXfCj5Wk0Pmqr+rwr6Bn89P65XoHlSzEn4S1heA==`,
verified against the npm registry metadata and the downloaded
tarball bytes. The published 4.11.1 tarball contains
`dist/lib/wallet-core.wasm` (10,360,198 bytes) with SHA-256
`4e2a2cc295d43a7b07c31f556e1de8be7c97e51856ba20fad39de4876eecce95`,
recorded in `apps/web/scripts/wasm-integrity.mjs`
(`EXPECTED_WALLET_CORE_VERSION = '4.11.1'`). Android AAR
remains 4.8.4, untouched.
