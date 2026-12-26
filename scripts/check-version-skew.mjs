// check-version-skew.mjs — B48/B44/B51/B52: the crypto
// dependency pins are a recorded set. Web Wallet Core, the
// Android AAR, noble/scure and viem move together through the
// qualification gate in docs/SUPPLY-CHAIN.md; this check fails
// when a pin changes without that record being updated, so a
// drive-by bump cannot slip past derivation/signing review.
import { readdirSync, readFileSync } from 'node:fs';
import { dirname, join } from 'node:path';
import { fileURLToPath } from 'node:url';

const root = join(dirname(fileURLToPath(import.meta.url)), '..');

// The qualified pin set. Update this record in the same change
// that qualifies a new version (docs/SUPPLY-CHAIN.md).
const RECORDED = {
  '@trustwallet/wallet-core (web)': '4.11.2',
  'wallet-core AAR (android)': '4.8.4',
  '@noble/curves': '2.5.2',
  '@noble/hashes': '2.5.1',
  '@scure/bip39': '2.5.0',
  viem: '2.58.15',
};

const webPkg = JSON.parse(
  readFileSync(join(root, 'apps/web/package.json'), 'utf8'),
);
const deps = { ...webPkg.dependencies, ...webPkg.devDependencies };
const aar = readdirSync(join(root, 'apps/android/app/libs')).find((name) =>
  /^wallet-core-[\d.]+\.aar$/.test(name),
);
const actual = {
  '@trustwallet/wallet-core (web)': deps['@trustwallet/wallet-core'],
  'wallet-core AAR (android)': aar?.match(/wallet-core-([\d.]+)\.aar/)?.[1],
  '@noble/curves': deps['@noble/curves'],
  '@noble/hashes': deps['@noble/hashes'],
  '@scure/bip39': deps['@scure/bip39'],
  viem: deps.viem,
};

const failures = [];
for (const [name, recorded] of Object.entries(RECORDED)) {
  const seen = actual[name];
  console.log(`${name}: recorded ${recorded}, tree ${seen ?? 'missing'}`);
  if (seen !== recorded) {
    failures.push(
      `${name} moved ${recorded} -> ${seen ?? 'missing'} without ` +
        'updating the qualification record',
    );
  }
}
if (actual['@trustwallet/wallet-core (web)'] !== actual['wallet-core AAR (android)']) {
  console.log(
    'note: web/Android Wallet Core skew is recorded and ' +
      'differential-tested per docs/SUPPLY-CHAIN.md (B48)',
  );
}
if (failures.length > 0) {
  console.error(`check-version-skew: ${failures.length} failure(s)`);
  for (const failure of failures) console.error(`- ${failure}`);
  process.exit(1);
}
console.log('check-version-skew: pin set matches the qualification record');
