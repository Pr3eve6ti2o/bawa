// Signing-path inventory gate (audit A029/A027, wave 2).
// Every exported sign* entry point in apps/web/src/wallet must be
// named in docs/SIGNING-PATHS.md, and the inventory must not name
// entry points that no longer exist. Counts are asserted so an
// empty scan fails instead of passing vacuously (B80).
import { describe, test } from 'node:test';
import assert from 'node:assert/strict';
import { readdirSync, readFileSync } from 'node:fs';
import { dirname, join } from 'node:path';
import { fileURLToPath } from 'node:url';

const root = join(dirname(fileURLToPath(import.meta.url)), '..');
const walletDir = join(root, 'apps/web/src/wallet');

function exportedSigners() {
  const names = new Set();
  let filesScanned = 0;
  for (const entry of readdirSync(walletDir)) {
    if (!entry.endsWith('.ts') || entry.endsWith('.test.ts')) continue;
    filesScanned += 1;
    const source = readFileSync(join(walletDir, entry), 'utf8');
    for (const match of source.matchAll(
      /export\s+(?:async\s+)?function\s+(sign[A-Z][A-Za-z0-9]*)/g,
    )) {
      names.add(match[1]);
    }
  }
  return { names, filesScanned };
}

describe('signing-path inventory', () => {
  test('every exported signer is inventoried, none stale', () => {
    const { names, filesScanned } = exportedSigners();
    assert.ok(filesScanned > 50, `scanned only ${filesScanned} wallet files`);
    assert.ok(names.size >= 15, `found only ${names.size} signers`);

    const inventory = readFileSync(
      join(root, 'docs/SIGNING-PATHS.md'),
      'utf8',
    );
    const inventoried = new Set(
      [...inventory.matchAll(/`(sign[A-Z][A-Za-z0-9]*)`/g)].map((m) => m[1]),
    );
    assert.ok(inventoried.size >= 15, 'inventory table looks empty');

    const missing = [...names].filter((name) => !inventoried.has(name));
    assert.deepEqual(
      missing,
      [],
      `signers missing from docs/SIGNING-PATHS.md: ${missing.join(', ')}`,
    );
    const stale = [...inventoried].filter((name) => !names.has(name));
    assert.deepEqual(
      stale,
      [],
      `inventory names signers that no longer exist: ${stale.join(', ')}`,
    );
  });

  test('broadcast split is stated in the inventory', () => {
    const inventory = readFileSync(
      join(root, 'docs/SIGNING-PATHS.md'),
      'utf8',
    );
    assert.match(inventory, /Send\s+broadcast runs on EVM chains/);
    assert.match(inventory, /unverified-paths build flag, off by default/);
  });
});
