// Regression tests for apps/web/scripts/generate-clear-signing-snapshot.mjs (1E-F23).
// The generator is a CLI: importing it must not run it, unexpected
// arguments must be rejected, and a missing/unreadable registry file
// must fail through the script's own fail(), not a raw traceback.
// The --check happy path against a real registry checkout is covered
// by CI's "Clear-signing snapshot drift check" (which clones the
// pinned registry); these tests use scratch dirs only, no network.
import { test } from 'node:test';
import assert from 'node:assert/strict';
import { spawnSync } from 'node:child_process';
import { mkdirSync, mkdtempSync, rmSync, writeFileSync } from 'node:fs';
import { tmpdir } from 'node:os';
import { join } from 'node:path';
import { fileURLToPath } from 'node:url';

const repoRoot = fileURLToPath(new URL('../', import.meta.url));
const GENERATOR = join(
  repoRoot,
  'apps',
  'web',
  'scripts',
  'generate-clear-signing-snapshot.mjs',
);

function runGenerator(args) {
  return spawnSync(process.execPath, [GENERATOR, ...args], {
    cwd: repoRoot,
    encoding: 'utf8',
  });
}

test('1E-F23: importing the generator runs nothing', () => {
  const result = spawnSync(
    process.execPath,
    ['-e', `import(${JSON.stringify(GENERATOR)}).then(() => console.log('imported'))`],
    { cwd: repoRoot, encoding: 'utf8' },
  );
  assert.equal(result.status, 0, result.stdout + result.stderr);
  assert.match(result.stdout, /imported/);
  assert.doesNotMatch(result.stderr, /Usage:/);
});

test('1E-F23: extra positional arguments are rejected', () => {
  const result = runGenerator(['/tmp/a', '/tmp/b']);
  assert.equal(result.status, 1, result.stdout + result.stderr);
  assert.match(result.stderr, /expected one <registry-dir>, got 2/);
});

test('1E-F23: an unknown flag is rejected, not mistaken for the registry dir', () => {
  const result = runGenerator(['--bogus', '/tmp/a']);
  assert.equal(result.status, 1, result.stdout + result.stderr);
  assert.match(result.stderr, /unknown argument: --bogus/);
});

test('1E-F23: a missing registry file fails through fail(), not a traceback', () => {
  const result = runGenerator(['--check', '/tmp/no-such-registry-1e-f23']);
  assert.equal(result.status, 1, result.stdout + result.stderr);
  assert.match(result.stderr, /ercs\/calldata-erc20-tokens\.json: cannot be read as JSON/);
  assert.match(result.stderr, /ENOENT/);
  assert.doesNotMatch(result.stderr, /\n\s+at\s/);
});

test('1E-F23: invalid registry JSON fails through fail(), not a traceback', () => {
  const dir = mkdtempSync(join(tmpdir(), 'bawa-f23-registry-'));
  try {
    mkdirSync(join(dir, 'ercs'), { recursive: true });
    writeFileSync(join(dir, 'ercs', 'calldata-erc20-tokens.json'), '{not json', 'utf8');
    const result = runGenerator(['--check', dir]);
    assert.equal(result.status, 1, result.stdout + result.stderr);
    assert.match(result.stderr, /ercs\/calldata-erc20-tokens\.json: cannot be read as JSON/);
    assert.doesNotMatch(result.stderr, /\n\s+at\s/);
  } finally {
    rmSync(dir, { recursive: true, force: true });
  }
});
