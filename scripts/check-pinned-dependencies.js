#!/usr/bin/env node
// check-pinned-dependencies.js — publish/build-time dependency-version
// check (repo-study Phase 3, item 30).
//
// A bad inter-package version must not ship silently. This check runs at
// publish/build time (CI `apps/web` job; see docs/release-procedure.md
// §2) and verifies the pins that have to agree across the repo:
//
//   1. `@trustwallet/wallet-core` is at its recorded pin in each
//      package.json and lockfile: apps/web 4.9.3, tools/hdwallet-gen
//      4.10.0 (recorded split, 2026-12-12, DECISIONS section 100;
//      the web bump is a separate qualification batch). The
//      lockfile half overlaps
//      scripts/check-lockfiles.mjs on purpose: that script runs BEFORE
//      `npm ci` (pre-install gate); this one runs at publish time.
//   2. The WASM hash in apps/web/scripts/wasm-integrity.mjs equals the
//      hash recorded in docs/adr/0001-wallet-core-pin.md (ADR-0001).
//      This is the pin the 4.8.4/4.9.3 prebuild incident showed was
//      missing: a stale WASM served with new glue.
//   3. The `@bawa/contracts` file: dependency in apps/web/package.json
//      must be the local `file:` path (so the workspace package is
//      always used, never a published version), and
//      packages/contracts/package.json must declare a version string.
//      A `file:` spec carries no version, so this check does NOT verify
//      any version agreement between the two — it verifies the wiring
//      (local path) plus the presence of a version to pin later.
//   4. Every direct Python dependency in requirements.txt appears at
//      the same version in requirements.lock.
//   5. (Dropped 2026-12-02, fix-audit-3 1E-F16.) Recorded patches used
//      to be checked here: each file in patches/ names its target
//      package and version, and the target must still be at that
//      version. But patches/ holds no .patch file (only README.md),
//      so the rule verified nothing — a vacuous pass. It was removed
//      rather than left as false confidence. Restore it when the first
//      real patch lands (the removed code is in git history); do not
//      seed a patch just to have one — a patch is a record of a
//      modification that was actually made. patches/README.md carries
//      the same note.
//   6. The recorded engine split (C-M39): the web WASM engine is
//      4.9.3 (check 1), tools/hdwallet-gen is 4.10.0, while the
//      Android AAR engine is 4.8.4 — a
//      split the owner decided (register M-04 gated), not drift.
//      Three records must agree on the Android side, all at 4.8.4:
//      ENGINE_VERSION in DerivationPolicy.kt, the AAR file in
//      apps/android/core/libs/, and the android-wallet engine in
//      registry/profiles.json. A mismatch fails until the split is
//      re-decided and all three are updated together.
//   7. The WASM integrity version cross-check (C-H06): the
//      wallet-core version in apps/web/package.json must equal the
//      version the WASM hash in wasm-integrity.mjs belongs to
//      (EXPECTED_WALLET_CORE_VERSION). Check 1 already pins the web
//      version, but nothing tied the package version to the hash —
//      a web bump that updates the pin without the hash would pass
//      the pin check and then hard-fail the build in copy-wasm.mjs.
//      A real web bump updates the version constant AND the hash
//      together, from the new published tarball. The tools tree
//      ships no WASM and is pinned separately in check 1.
//
// Usage: node scripts/check-pinned-dependencies.js [repo-root]
// Exit 0 = all pins agree; exit 1 = at least one mismatch (names the
// file and the values). No network access; reads local files only.
import { existsSync, readdirSync, readFileSync } from 'node:fs';
import { join, resolve } from 'node:path';
import { fileURLToPath } from 'node:url';
import { WALLET_CORE_INTEGRITY, WALLET_CORE_TOOLS_INTEGRITY } from './check-lockfiles.mjs';

const root = process.argv[2] ?? process.cwd();
const failures = [];
const fail = (message) => failures.push(message);

// A package name interpolated into a RegExp must be escaped: names may
// contain '.' (a regex wildcard) — without escaping, `foo.bar` would
// also match `fooXbar` (fix-audit-2 L-25).
function escapeRegExp(value) {
  return value.replace(/[.*+?^${}()|[\]\\]/g, '\\$&');
}

// Phase 4, F-14: a missing or unreadable file is a recorded
// failure, not an uncaught throw — importing or running this check
// must fail cleanly with the file named, never a traceback.
function readJson(path) {
  try {
    return JSON.parse(readFileSync(join(root, path), 'utf8'));
  } catch (error) {
    fail(`${path}: cannot be read (${error instanceof Error ? error.message : String(error)})`);
    return null;
  }
}

function readText(path) {
  try {
    return readFileSync(join(root, path), 'utf8');
  } catch (error) {
    fail(`${path}: cannot be read (${error instanceof Error ? error.message : String(error)})`);
    return '';
  }
}

function main() {
  // 1. wallet-core pins: package.json specs + lockfile resolutions,
  // each tree at its recorded version (web 4.9.3, tools 4.10.0).
  const PINS = [
    { pkg: 'apps/web/package.json', lock: 'apps/web/package-lock.json', version: '4.9.3', integrity: WALLET_CORE_INTEGRITY },
    { pkg: 'tools/hdwallet-gen/package.json', lock: 'tools/hdwallet-gen/package-lock.json', version: '4.10.0', integrity: WALLET_CORE_TOOLS_INTEGRITY },
  ];
  for (const pin of PINS) {
    const pkg = readJson(pin.pkg);
    const spec = pkg?.dependencies?.['@trustwallet/wallet-core'];
    if (spec !== pin.version) {
      fail(`${pin.pkg}: @trustwallet/wallet-core spec must be exactly ${pin.version} (got ${spec ?? 'missing'})`);
    }
    const lock = readJson(pin.lock);
    const lockSpec = lock?.packages?.['']?.dependencies?.['@trustwallet/wallet-core'];
    const resolved = lock?.packages?.['node_modules/@trustwallet/wallet-core']?.version;
    if (lockSpec !== pin.version || resolved !== pin.version) {
      fail(`${pin.lock}: @trustwallet/wallet-core must resolve ${pin.version} (spec: ${lockSpec ?? 'missing'}, resolved: ${resolved ?? 'missing'})`);
    }
    // 1E-F16: the integrity is compared exactly against the known-good
    // value for that tree (shared with check-lockfiles.mjs, the
    // pre-install gate), not merely checked for a sha512- prefix —
    // an attacker-chosen sha512 hash used to pass.
    const integrity = lock?.packages?.['node_modules/@trustwallet/wallet-core']?.integrity;
    if (integrity !== pin.integrity) {
      fail(`${pin.lock}: @trustwallet/wallet-core integrity must be the pinned ${pin.version} integrity (got ${integrity ?? 'missing'})`);
    }
  }

  // 2. WASM hash agreement: wasm-integrity.mjs vs ADR-0001. The ADR
  // also records the tools 4.10.0 integrity for the split.
  const wasmIntegrity = readText('apps/web/scripts/wasm-integrity.mjs');
  const hashMatch = wasmIntegrity.match(/EXPECTED_WASM_SHA256\s*=\s*'([0-9a-f]{64})'/);
  if (!hashMatch) {
    fail('apps/web/scripts/wasm-integrity.mjs: EXPECTED_WASM_SHA256 not found');
  } else {
    const adr = readText('docs/adr/0001-wallet-core-pin.md');
    if (!adr.includes(hashMatch[1])) {
      fail(`docs/adr/0001-wallet-core-pin.md: does not record the WASM hash ${hashMatch[1]} from wasm-integrity.mjs`);
    }
    // 1E-F16: the ADR also records the known-good tarball integrity,
    // so the pin record and the gate cannot drift apart silently.
    if (!adr.includes(WALLET_CORE_INTEGRITY)) {
      fail('docs/adr/0001-wallet-core-pin.md: does not record the pinned wallet-core integrity hash');
    }
    if (!adr.includes(WALLET_CORE_TOOLS_INTEGRITY)) {
      fail('docs/adr/0001-wallet-core-pin.md: does not record the pinned tools wallet-core integrity hash');
    }
  }

  // 3. @bawa/contracts file: dependency matches the local package version.
  const webPkg = readJson('apps/web/package.json');
  const contractsSpec = webPkg?.dependencies?.['@bawa/contracts'];
  const contractsPkg = readJson('packages/contracts/package.json');
  if (contractsSpec !== `file:../../packages/contracts`) {
    fail(`apps/web/package.json: @bawa/contracts must be file:../../packages/contracts (got ${contractsSpec ?? 'missing'})`);
  }
  if (typeof contractsPkg?.version !== 'string' || contractsPkg.version.length === 0) {
    fail('packages/contracts/package.json: version missing');
  }

  // 4. Python direct deps: requirements.txt vs requirements.lock.
  const txtPins = new Map();
  for (const line of readText('requirements.txt').split('\n')) {
    const trimmed = line.trim();
    if (!trimmed || trimmed.startsWith('#')) continue;
    const match = trimmed.match(/^([A-Za-z0-9_.-]+)==([^\s;]+)/);
    if (match) txtPins.set(match[1].toLowerCase(), match[2]);
  }
  const lockText = readText('requirements.lock');
  for (const [name, version] of txtPins) {
    const pattern = new RegExp(`^${escapeRegExp(name)}==${version.replace(/\./g, '\\.')}(\\s|\\\\|$)`, 'mi');
    if (!pattern.test(lockText)) {
      fail(`requirements.lock: ${name}==${version} from requirements.txt is not pinned at the same version`);
    }
  }

  // 6. Recorded engine split (C-M39): Android AAR 4.8.4 vs web WASM
  // 4.9.3. The split is a decision, not drift — but only while all
  // three Android records agree on it. A lone bump of any one (a new
  // AAR, a code constant, a registry edit) fails until the split is
  // re-decided and all three move together.
  const ANDROID_ENGINE_VERSION = '4.8.4';
  const derivationPolicy = readText('apps/android/core/src/main/java/com/bawa/wallet/core/DerivationPolicy.kt');
  const engineVersionMatch = derivationPolicy.match(/ENGINE_VERSION\s*=\s*"([0-9.]+)"/);
  if (!engineVersionMatch) {
    fail('apps/android/core/src/main/java/com/bawa/wallet/core/DerivationPolicy.kt: ENGINE_VERSION not found');
  } else if (engineVersionMatch[1] !== ANDROID_ENGINE_VERSION) {
    fail(`DerivationPolicy.kt: ENGINE_VERSION must be the recorded Android engine ${ANDROID_ENGINE_VERSION} (got ${engineVersionMatch[1]})`);
  }
  const libsDir = join(root, 'apps/android/core/libs');
  const aars = existsSync(libsDir)
    ? readdirSync(libsDir).filter((entry) => entry.startsWith('wallet-core-') && entry.endsWith('.aar'))
    : [];
  if (aars.length === 0) {
    fail('apps/android/core/libs: no wallet-core-*.aar found');
  }
  for (const aar of aars) {
    if (!aar.startsWith(`wallet-core-${ANDROID_ENGINE_VERSION}`)) {
      fail(`apps/android/core/libs/${aar}: Android AAR must be the recorded engine ${ANDROID_ENGINE_VERSION}`);
    }
  }
  const profiles = readJson('registry/profiles.json');
  const androidProfile = Array.isArray(profiles)
    ? profiles.find((profile) => profile?.id === 'android-wallet')
    : undefined;
  const profileEngineVersion = androidProfile?.engine?.version;
  if (profileEngineVersion !== ANDROID_ENGINE_VERSION) {
    fail(`registry/profiles.json: android-wallet engine version must be the recorded Android engine ${ANDROID_ENGINE_VERSION} (got ${profileEngineVersion ?? 'missing'})`);
  }

  // 7. WASM integrity version cross-check (C-H06): the web
  // wallet-core version must equal the version the WASM hash
  // belongs to. A web bump without the hash updated would
  // otherwise reach copy-wasm.mjs and fail the build there; this
  // fails it here, naming the remedy. Tools ships no WASM.
  const integrityVersionMatch = wasmIntegrity.match(/EXPECTED_WALLET_CORE_VERSION\s*=\s*'([0-9]+\.[0-9]+\.[0-9]+)'/);
  if (!integrityVersionMatch) {
    fail('apps/web/scripts/wasm-integrity.mjs: EXPECTED_WALLET_CORE_VERSION not found');
  } else {
    for (const file of ['apps/web/package.json']) {
      const pkg = readJson(file);
      const spec = pkg?.dependencies?.['@trustwallet/wallet-core'];
      if (spec !== integrityVersionMatch[1]) {
        fail(`${file}: @trustwallet/wallet-core spec ${spec ?? 'missing'} does not match the WASM integrity version ${integrityVersionMatch[1]} in wasm-integrity.mjs — update the version constant and the hash together, from the new published tarball`);
      }
    }
  }

  if (failures.length > 0) {
    console.error('check-pinned-dependencies: FAILED');
    for (const message of failures) console.error(`  ${message}`);
    process.exit(1);
  }
  console.log('check-pinned-dependencies: all pins agree');

}

// Phase 4, F-14: the checks run only when this file is the entry
// point. Importing it must not execute them — and must never
// process.exit(1) on the importer. (Same robust main-guard form
// as scripts/secret-scan.mjs.)
const isMain = (() => {
  try {
    return resolve(process.argv[1]) === fileURLToPath(import.meta.url);
  } catch {
    return false;
  }
})();
if (isMain) main();
