// Integrity pin for the Trust Wallet Core WASM binary (T47).
//
// The published @trustwallet/wallet-core@4.9.3 tarball (the repository's
// Phase 4 pin) contains dist/lib/wallet-core.wasm with this SHA-256.
// scripts/copy-wasm.mjs refuses to copy a binary whose hash differs, so a
// tampered or accidentally replaced file in node_modules cannot silently
// ship as the app's crypto engine. What this pin does NOT mean: the hash
// pins the published tarball's bytes — it is not an audit of the WASM
// binary itself. wallet-core.wasm is a build artefact, never committed,
// so it cannot be verified from this tree; any claim that 'the WASM was
// audited' would be false (DA-182). If the wallet-core version is ever
// bumped, update this hash from the new published tarball and record the
// source (registry tarball hash) in the change — never from a local build.
import { createHash } from 'node:crypto';

export const EXPECTED_WASM_SHA256 =
  '13a18a380202879c6877bccd38621e1af58f65b923dbe4d438dbffdd32c77217';

// The wallet-core version this hash belongs to (C-H06). The hash pins
// the published tarball's bytes, but a version bump without this hash
// (and this version) updated breaks the build in copy-wasm.mjs —
// Dependabot PR #9 (4.9.3 -> 4.10.0) did exactly that: it bumped
// tools/hdwallet-gen/package.json only. check-pinned-dependencies.js
// check 7 cross-checks the package.json versions against this
// constant, so a version bump without a hash update fails at PR time
// instead of at build time. A real bump updates this version AND the
// hash together, from the new published tarball.
export const EXPECTED_WALLET_CORE_VERSION = '4.9.3';

export function sha256Hex(data) {
  return createHash('sha256').update(data).digest('hex');
}

export function verifyWasmHash(data) {
  return sha256Hex(data) === EXPECTED_WASM_SHA256;
}
