# Supply chain and dependency qualification

How a builder keeps Bawa's dependencies trustworthy: pinned
versions, a release-age cooldown before updates are proposed,
signature checks, a bill of materials, and a qualification
gate for the crypto libraries. The checks named here run in
the manual security-audit workflow
(`.github/workflows/security-audit.yml`); making scans
blocking on every pull request is a separate owner decision
recorded in that file.

## Release-age cooldown (B42)

Dependabot version updates wait before proposing a fresh
release: 7 days by default, 30 for a major, 3 for a patch
(`.github/dependabot.yml`). A compromised or broken release
gets time to be noticed and withdrawn before it reaches a
pull request here. Install scripts stay disabled
(`ignore-scripts=true` in `.npmrc`), and GitHub Actions are
pinned to full commit SHAs.

## Signature checks and SBOM (B42)

- `npm audit signatures` runs for `apps/web` and
  `tools/hdwallet-gen` in the security-audit workflow, after
  an `npm ci --ignore-scripts` install, verifying registry
  signatures for the installed tree.
- `node scripts/generate-sbom.mjs --out sbom.cdx.json` emits
  a CycloneDX bill of materials from the committed lockfiles:
  every package name, version and licence a build contains.
- Release provenance for a published build: record the commit
  hash, the lockfile hashes and the SBOM together, and publish
  the SHA-256 of the built bundle beside the release so a
  builder can rebuild from the tagged source and compare.

## Crypto dependency qualification (B44, B48, B51, B52)

The signing stack moves as one recorded set, never as
drive-by bumps. `scripts/check-version-skew.mjs` holds the
qualified pin set and fails when a pin changes without the
record being updated in the same change.

Current recorded set: Wallet Core web 4.11.1, Android AAR
4.8.4, `@noble/curves` 1.9.1, `@noble/hashes` 1.8.0,
`@scure/bip39` 2.4.0, `viem` 2.58.0.

Qualification for the next batched upgrade (Wallet Core
4.11.2, `@scure/bip39` 2.5.0, `viem` 2.58.14, and the
Solana/TON library updates) means, in one change:

1. Read the upstream changelog for derivation, signing and
   validation behaviour changes (for Wallet Core 4.11.2:
   the zcash branch id, Cardano passphrase refusal and UTXO
   validation items).
2. Run the derivation and signing test suites on both
   platforms; the same recovery phrase must produce the same
   addresses and signatures before and after.
3. Rebuild the web bundle and compare its size and the WASM
   artefact against the previous build.
4. Update the recorded pin set in
   `scripts/check-version-skew.mjs` and the notices
   (`THIRD-PARTY-NOTICES` plus its published copy) in the
   same change.

The noble 1.x to 2.x migration (B51) is its own dedicated
change, not part of a batch: the noble/scure importers across
the web source are inventoried first, breaking changes are
worked through file by file, and signing defaults are
re-verified against the oracle tests before the pins move.

## Android AAR skew (B48)

The Android app links a Wallet Core 4.8.4 AAR built from the
pinned upstream tag (provenance in
`apps/android/app/libs/PROVENANCE.md` and
`apps/android/TWC-AAR.md`), while the web app uses the npm
package at 4.11.1. Until the AAR is rebuilt at the web
version, the builder keeps the skew explicit:

- The recorded set above names both versions; the skew check
  prints them on every run.
- Derivation and signing vectors are shared expectations:
  the same phrase and path must yield the same address on
  Android and web, and a divergence fails qualification.
- Gradle dependency locking is on
  (`apps/android/app/gradle.lockfile`); regenerating
  verification metadata is part of the next AAR rebuild so
  the new artefact lands with its checksums recorded.

Swap SDKs sit on the signing path, so their upgrades follow
this same gate: exact pin, changelog read, diff review of
the calldata-building code, then the signing suites.
