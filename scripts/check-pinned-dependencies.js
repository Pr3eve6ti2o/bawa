#!/usr/bin/env node
// check-pinned-dependencies.js — publish/build-time dependency-version
// check (repo-study Phase 3, item 30).
//
// A bad inter-package version must not ship silently. This check runs at
// publish/build time (CI `apps/web` job; see docs/release-procedure.md
// §2) and verifies the pins that have to agree across the repo:
//
//   1. `@trustwallet/wallet-core` is exactly 4.9.3 in BOTH package.json
//      files (apps/web, tools/hdwallet-gen) and BOTH lockfiles resolve
//      4.9.3 (spec + resolved). The lockfile half overlaps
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
//   5. Every file in patches/ names its target package and version, and
//      the target is still at that version. A patch whose target moved
//      fails until it is updated or removed — patches are replayable
//      records, not undocumented local edits.
//   6. The recorded engine split (C-M39): the web WASM engine is
//      4.9.3 (check 1) while the Android AAR engine is 4.8.4 — a
//      split the owner decided (register M-04 gated), not drift.
//      Three records must agree on the Android side, all at 4.8.4:
//      ENGINE_VERSION in DerivationPolicy.kt, the AAR file in
//      apps/android/core/libs/, and the android-wallet engine in
//      registry/profiles.json. A mismatch fails until the split is
//      re-decided and all three are updated together.
//   7. The WASM integrity version cross-check (C-H06): the
//      wallet-core version in BOTH package.json files must equal the
//      version the WASM hash in wasm-integrity.mjs belongs to
//      (EXPECTED_WALLET_CORE_VERSION). Check 1 already pins 4.9.3,
//      but nothing tied the package version to the hash — a bump
//      that updates the pin without the hash (Dependabot PR #9:
//      4.9.3 -> 4.10.0, package.json only) would pass the pin check
//      and then hard-fail the build in copy-wasm.mjs. A real bump
//      updates the version constant AND the hash together, from the
//      new published tarball.
//
// Usage: node scripts/check-pinned-dependencies.js [repo-root]
// Exit 0 = all pins agree; exit 1 = at least one mismatch (names the
// file and the values). No network access; reads local files only.
import { existsSync, readdirSync, readFileSync } from 'node:fs';
import { join, resolve } from 'node:path';
import { fileURLToPath } from 'node:url';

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
  // 1. wallet-core pin: package.json specs + lockfile resolutions.
  const WALLET_CORE = '4.9.3';
  const packageJsons = ['apps/web/package.json', 'tools/hdwallet-gen/package.json'];
  const lockfiles = ['apps/web/package-lock.json', 'tools/hdwallet-gen/package-lock.json'];
  for (const file of packageJsons) {
    const pkg = readJson(file);
    const spec = pkg?.dependencies?.['@trustwallet/wallet-core'];
    if (spec !== WALLET_CORE) {
      fail(`${file}: @trustwallet/wallet-core spec must be exactly ${WALLET_CORE} (got ${spec ?? 'missing'})`);
    }
  }
  for (const file of lockfiles) {
    const lock = readJson(file);
    const spec = lock?.packages?.['']?.dependencies?.['@trustwallet/wallet-core'];
    const resolved = lock?.packages?.['node_modules/@trustwallet/wallet-core']?.version;
    if (spec !== WALLET_CORE || resolved !== WALLET_CORE) {
      fail(`${file}: @trustwallet/wallet-core must resolve ${WALLET_CORE} (spec: ${spec ?? 'missing'}, resolved: ${resolved ?? 'missing'})`);
    }
  }

  // 2. WASM hash agreement: wasm-integrity.mjs vs ADR-0001.
  const wasmIntegrity = readText('apps/web/scripts/wasm-integrity.mjs');
  const hashMatch = wasmIntegrity.match(/EXPECTED_WASM_SHA256\s*=\s*'([0-9a-f]{64})'/);
  if (!hashMatch) {
    fail('apps/web/scripts/wasm-integrity.mjs: EXPECTED_WASM_SHA256 not found');
  } else {
    const adr = readText('docs/adr/0001-wallet-core-pin.md');
    if (!adr.includes(hashMatch[1])) {
      fail(`docs/adr/0001-wallet-core-pin.md: does not record the WASM hash ${hashMatch[1]} from wasm-integrity.mjs`);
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

  // 5. Recorded patches: each names its target; the target is still there.
  const patchesDir = join(root, 'patches');
  if (existsSync(patchesDir)) {
    for (const entry of readdirSync(patchesDir)) {
      if (!entry.endsWith('.patch')) continue;
      const content = readText(join('patches', entry));
      const target = content.match(/^# Target:\s*(\S+)@(\S+)\s*$/m);
      if (!target) {
        fail(`patches/${entry}: must start with a "# Target: <package>@<version>" header`);
        continue;
      }
      const [, pkg, version] = target;
      const inWebLock = (() => {
        try {
          const lock = readJson('apps/web/package-lock.json');
          return lock?.packages?.[`node_modules/${pkg}`]?.version === version;
        } catch {
          return false;
        }
      })();
      const inToolsLock = (() => {
        try {
          const lock = readJson('tools/hdwallet-gen/package-lock.json');
          return lock?.packages?.[`node_modules/${pkg}`]?.version === version;
        } catch {
          return false;
        }
      })();
      const inPythonLock = new RegExp(`^${escapeRegExp(pkg)}==${version.replace(/\./g, '\\.')}(\\s|\\\\|$)`, 'mi').test(lockText);
      if (!inWebLock && !inToolsLock && !inPythonLock) {
        fail(`patches/${entry}: target ${pkg}@${version} is not at that version in any lockfile — update or remove the patch`);
      }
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

  // 7. WASM integrity version cross-check (C-H06): the wallet-core
  // version in both package.json files must equal the version the
  // WASM hash belongs to. A version bump without the hash updated
  // (Dependabot PR #9) would otherwise reach copy-wasm.mjs and fail
  // the build there; this fails it here, naming the remedy.
  const integrityVersionMatch = wasmIntegrity.match(/EXPECTED_WALLET_CORE_VERSION\s*=\s*'([0-9]+\.[0-9]+\.[0-9]+)'/);
  if (!integrityVersionMatch) {
    fail('apps/web/scripts/wasm-integrity.mjs: EXPECTED_WALLET_CORE_VERSION not found');
  } else {
    for (const file of packageJsons) {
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
