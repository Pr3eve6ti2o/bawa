// check-wallet-core-disposal.mjs — B49 downstream duties lint.
// Wallet Core objects wrap native memory: every creation site
// in non-test code must live in a file that disposes objects
// with .delete(), and mnemonic creation must be gated by an
// isValid check (an invalid mnemonic can abort the WASM
// module instead of returning an error).
//
// Known ungated sites are listed with an exact count so the
// lint passes today and fails the moment a new ungated site
// appears or a listed file grows another one. Removing a site
// from this list is the fix; raising a count is not.
import { readdirSync, readFileSync, statSync } from 'node:fs';
import { dirname, join, relative } from 'node:path';
import { fileURLToPath } from 'node:url';

const root = join(dirname(fileURLToPath(import.meta.url)), '..');

// file -> number of createWithMnemonic sites currently without
// a same-file isValid gate (callers validate upstream today).
const KNOWN_UNGATED = new Map([
  ['apps/web/src/wallet/send.ts', 2],
  ['apps/web/src/wallet/stonfi-signing.ts', 1],
]);

export function analyseSource(relPath, source) {
  const failures = [];
  const creations =
    (source.match(/createWithMnemonic\s*\(/g) ?? []).length +
    (source.match(/HDWallet\.create\s*\(/g) ?? []).length +
    (source.match(/PrivateKey\.createWithData\s*\(/g) ?? []).length;
  if (creations === 0) return failures;
  if (!source.includes('.delete()')) {
    failures.push(
      `${relPath}: creates Wallet Core objects but never calls .delete()`,
    );
  }
  const mnemonicCreations =
    (source.match(/createWithMnemonic\s*\(/g) ?? []).length;
  const gated =
    source.includes('Mnemonic.isValid') ||
    source.includes('assertValidMnemonic');
  if (mnemonicCreations > 0 && !gated) {
    const known = KNOWN_UNGATED.get(relPath) ?? 0;
    if (mnemonicCreations > known) {
      failures.push(
        `${relPath}: ${mnemonicCreations} createWithMnemonic site(s) ` +
          `without an isValid gate (known allowance ${known})`,
      );
    }
  }
  return failures;
}

function walk(dir, out = []) {
  for (const entry of readdirSync(dir)) {
    if (entry === 'node_modules') continue;
    const path = join(dir, entry);
    if (statSync(path).isDirectory()) walk(path, out);
    else if (/\.(ts|tsx|js|mjs)$/.test(entry) && !/\.test\./.test(entry)) {
      out.push(path);
    }
  }
  return out;
}

if (process.argv[1] === fileURLToPath(import.meta.url)) {
  const files = [
    ...walk(join(root, 'apps/web/src')),
    ...walk(join(root, 'tools')),
  ];
  const failures = files.flatMap((path) =>
    analyseSource(relative(root, path), readFileSync(path, 'utf8')),
  );
  if (failures.length > 0) {
    console.error(
      `check-wallet-core-disposal: ${failures.length} failure(s)`,
    );
    for (const failure of failures) console.error(`- ${failure}`);
    process.exit(1);
  }
  console.log(
    `check-wallet-core-disposal: ${files.length} files scanned, ` +
      'disposal and isValid gates hold',
  );
}
