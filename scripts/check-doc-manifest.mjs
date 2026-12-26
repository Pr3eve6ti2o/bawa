// check-doc-manifest.mjs — docs-vs-manifest drift gate (audit rows
// B50/B79, 2026-12-26). Fails when a checked document names a package
// version or presence claim that apps/web/package.json contradicts:
//   - ADR-0001 current pin matches the manifest wallet-core version.
//   - ADR-0005 carries no live `mnemonic` 0.21 adoption row.
//   - The toolchain doc marks fast-check PROPOSED while it is absent
//     from the manifest (and the marker must go once it is added).
// Run: node scripts/check-doc-manifest.mjs

import { readFileSync } from 'node:fs';
import { dirname, join } from 'node:path';
import { fileURLToPath } from 'node:url';

const root = join(dirname(fileURLToPath(import.meta.url)), '..');
const read = (path) => readFileSync(join(root, path), 'utf8');
const manifest = JSON.parse(read('apps/web/package.json'));
const deps = { ...manifest.dependencies, ...manifest.devDependencies };
const failures = [];

const walletCore = deps['@trustwallet/wallet-core'];
const adr1 = read('docs/adr/0001-wallet-core-pin.md');
if (!adr1.includes(`current web pin ${walletCore}`)) {
  failures.push(`ADR-0001 current pin does not match manifest wallet-core ${walletCore}`);
}

const adr5 = read('docs/adr/0005-adopted-libraries.md');
if (!('mnemonic' in deps) && /\|\s*`mnemonic`\s*\|\s*0\.21\s*\|/.test(adr5)) {
  failures.push('ADR-0005 still lists mnemonic 0.21 as adopted; it is absent from the manifest');
}
if (!adr5.includes('@noble/curves')) {
  failures.push('ADR-0005 does not record noble signing alongside Wallet Core');
}

const toolchain = read('docs/SECURITY-AUDIT-TOOLCHAIN.md');
const fastCheckPresent = 'fast-check' in deps;
if (!fastCheckPresent && !toolchain.includes('PROPOSED 4.10.2')) {
  failures.push('toolchain doc presents fast-check as present; mark it PROPOSED or add the dependency');
}
if (fastCheckPresent && toolchain.includes('PROPOSED 4.10.2')) {
  failures.push('fast-check is in the manifest; remove the PROPOSED marker from the toolchain doc');
}

if (failures.length > 0) {
  for (const failure of failures) console.error(`doc-manifest: ${failure}`);
  process.exitCode = 1;
} else {
  console.log('doc-manifest: ADR/toolchain claims match apps/web/package.json');
}
