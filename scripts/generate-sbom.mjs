// generate-sbom.mjs — B42: a CycloneDX software bill of
// materials from the committed npm lockfiles, so a builder can
// see exactly which package versions a build contains.
// Usage: node scripts/generate-sbom.mjs [--out sbom.cdx.json]
import { existsSync, readFileSync, writeFileSync } from 'node:fs';
import { dirname, join } from 'node:path';
import { fileURLToPath } from 'node:url';

const root = join(dirname(fileURLToPath(import.meta.url)), '..');
const LOCKFILES = [
  'package-lock.json',
  'apps/web/package-lock.json',
  'tools/hdwallet-gen/package-lock.json',
  'captcha/package-lock.json',
];

const components = new Map();
for (const lockfile of LOCKFILES) {
  const path = join(root, lockfile);
  if (!existsSync(path)) continue;
  const lock = JSON.parse(readFileSync(path, 'utf8'));
  for (const [location, entry] of Object.entries(lock.packages ?? {})) {
    if (!location.includes('node_modules/') || !entry.version) continue;
    const name = location.split('node_modules/').pop();
    const key = `${name}@${entry.version}`;
    if (!components.has(key)) {
      components.set(key, {
        type: 'library',
        name,
        version: entry.version,
        purl: `pkg:npm/${name}@${entry.version}`,
        ...(entry.license ? { licenses: [{ license: { name: entry.license } }] } : {}),
        properties: [{ name: 'bawa:lockfile', value: lockfile }],
      });
    }
  }
}

const sbom = {
  bomFormat: 'CycloneDX',
  specVersion: '1.5',
  version: 1,
  metadata: {
    component: { type: 'application', name: 'bawa' },
    tools: [{ name: 'scripts/generate-sbom.mjs' }],
  },
  components: [...components.values()].sort((a, b) =>
    `${a.name}@${a.version}`.localeCompare(`${b.name}@${b.version}`),
  ),
};

const outIndex = process.argv.indexOf('--out');
const text = JSON.stringify(sbom, null, 2) + '\n';
if (outIndex >= 0 && process.argv[outIndex + 1]) {
  writeFileSync(process.argv[outIndex + 1], text);
  console.log(
    `generate-sbom: ${sbom.components.length} components written`,
  );
} else {
  process.stdout.write(text);
}
