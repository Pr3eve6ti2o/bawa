// check-lockfiles.mjs — wallet-core lockfile pin verification (T44-F5).
//
// Exported for unit testing (tests/lockfiles.test.mjs). quality-gates.mjs
// runs it BEFORE any `npm ci`, so a tampered lockfile is caught before
// its code is installed or executed — the check used to run last, after
// the install and the test suites had already run against whatever the
// lockfile said.
//
// F-27 (kept): parse each lockfile as JSON and verify BOTH the spec and
// the resolution are 4.9.3. A string-presence check would pass a lockfile
// that merely mentions the pin in a comment or another entry.
// T44-F5 (added): version strings alone do not establish provenance —
// a tampered lockfile could pin 4.9.3 while pointing `resolved` at a
// hostile registry or an `integrity` hash the attacker chose. Require
// the npm registry URL and a sha512 integrity hash.
// 1E-F16: a sha512 *prefix* alone does not establish provenance
// either — any attacker-chosen sha512 hash passes it. The integrity
// is now compared exactly against the known-good 4.9.3 value below
// (the value in both lockfiles, verified first-hand 2026-12-02; also
// recorded in docs/adr/0001-wallet-core-pin.md). On upgrade, change
// this constant, the ADR record and both lockfiles together.
export const WALLET_CORE_INTEGRITY =
  'sha512-u3qRg55bmjWATkNaUWfL08WAYZBEHRwlugLUXTWtzaLBWk6ztPn/1rqmtb/NeTI+LcKoS5RO5r4Xej2J0uyUbA==';
import { existsSync, lstatSync, readFileSync } from 'node:fs';
import { dirname, isAbsolute, join, resolve } from 'node:path';
import { fileURLToPath } from 'node:url';

const REGISTRY_URL = 'https://registry.npmjs.org/';

const FILES = [
  // The two trees that pin wallet-core: the version must be 4.9.3.
  { file: 'apps/web/package-lock.json', required: true },
  { file: 'tools/hdwallet-gen/package-lock.json', required: true },
  // L-23: the root lockfile carries no wallet-core dependency, so it
  // must not resolve one. Absent is the expected state; if an entry
  // ever appears there it must still be the pinned 4.9.3 with a
  // registry URL and a sha512 integrity hash.
  { file: 'package-lock.json', required: false },
];

// Reject symlinked parent directories rather than reading outside the worktree.
function inspect(root, file) {
  const parts = file.split('/');
  if (isAbsolute(file) || parts.some(part => !part || part === '.' || part === '..')) {
    throw new Error('Invalid repository path');
  }
  let absolute = root;
  for (let index = 0; index < parts.length; index += 1) {
    absolute = join(absolute, parts[index]);
    const stat = lstatSync(absolute);
    if (index === parts.length - 1) return { absolute, stat };
    if (!stat.isDirectory()) throw new Error('Non-directory parent');
  }
}

export function lockfiles(root, files = FILES) {
  let passed = true;
  for (const wanted of files) {
    // Entries are { file, required } (required: the lockfile must pin
    // wallet-core 4.9.3). A bare string keeps the old call shape and
    // means required: true.
    const file = typeof wanted === 'string' ? wanted : wanted.file;
    const required = typeof wanted === 'string' ? true : wanted.required !== false;
    try {
      if (!existsSync(join(root, file))) throw new Error('Missing lockfile');
      const { absolute, stat } = inspect(root, file);
      if (!stat.isFile()) throw new Error('Not a regular lockfile');
      const lock = JSON.parse(readFileSync(absolute, 'utf8'));
      const spec = lock?.packages?.['']?.dependencies?.['@trustwallet/wallet-core'];
      const entry = lock?.packages?.['node_modules/@trustwallet/wallet-core'];
      if (entry === undefined) {
        // No wallet-core entry at all: fine only where the pin is not
        // required (the root lockfile); a required tree without the
        // pin fails.
        if (required) {
          console.error(
            `  ${file}: wallet-core pin must be 4.9.3 (spec: ${spec ?? 'missing'}, resolved: missing)`,
          );
          passed = false;
        }
        continue;
      }
      const resolved = entry?.version;
      if (spec !== '4.9.3' || resolved !== '4.9.3') {
        console.error(
          `  ${file}: wallet-core pin must be 4.9.3 (spec: ${spec ?? 'missing'}, resolved: ${resolved ?? 'missing'})`,
        );
        passed = false;
        continue;
      }
      if (typeof entry?.resolved !== 'string' || !entry.resolved.startsWith(REGISTRY_URL)) {
        console.error(
          `  ${file}: wallet-core resolved URL must start with ${REGISTRY_URL}`,
        );
        passed = false;
      }
      if (entry?.integrity !== WALLET_CORE_INTEGRITY) {
        console.error(
          `  ${file}: wallet-core integrity must be the pinned 4.9.3 integrity ${WALLET_CORE_INTEGRITY} (got ${entry?.integrity ?? 'missing'})`,
        );
        passed = false;
      }
    } catch {
      console.error(`  ${file}: lockfile is missing or unreadable`);
      passed = false;
    }
  }
  return passed;
}

// CLI entry (1E-F10): `node scripts/check-lockfiles.mjs` exits 0 when
// every lockfile pins wallet-core 4.9.3 from the npm registry with a
// sha512 integrity hash, 1 otherwise. quality-gates.mjs imports
// lockfiles() instead; the CI web job runs this file directly, before
// any `npm ci`.
const invokedAsScript =
  process.argv[1] !== undefined &&
  resolve(process.argv[1]) === fileURLToPath(import.meta.url);
if (invokedAsScript) {
  const root = resolve(dirname(fileURLToPath(import.meta.url)), '..');
  process.exitCode = lockfiles(root) ? 0 : 1;
}
