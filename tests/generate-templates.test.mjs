// Regression tests for scripts/generate-templates/ (1E-F18).
// The templates are copied verbatim into generated projects, so these
// tests exercise the template files themselves: the chain lists are
// parsed from source (neither template is importable — both run as
// CLIs on import), and the walk-up / zero-fixture behaviour is checked
// by generating real projects and running the copied templates.
import { afterEach, beforeEach, describe, test } from 'node:test';
import assert from 'node:assert/strict';
import { spawnSync } from 'node:child_process';
import {
  copyFileSync,
  cpSync,
  mkdirSync,
  mkdtempSync,
  readFileSync,
  rmSync,
  writeFileSync,
} from 'node:fs';
import { tmpdir } from 'node:os';
import { join } from 'node:path';
import { fileURLToPath } from 'node:url';

const repoRoot = fileURLToPath(new URL('../', import.meta.url));
const generatedRoot = join(repoRoot, 'generated');

function runNode(args, cwd) {
  return spawnSync(process.execPath, args, {
    cwd,
    encoding: 'utf8',
    timeout: 120_000,
  });
}

// Stub repo engine for the template tests. The real derive.js needs
// @trustwallet/wallet-core installed (tools/hdwallet-gen/node_modules),
// which CI's root-tests job does not install — and these tests are
// about the TEMPLATES (walk-up resolution, fixture counting), not the
// engine (the engine has its own smoke tests). The stub mimics the
// derive.js CLI contract for the BTC fixture only: the fixture xpub
// derives the fixture addresses, anything else is rejected as an
// invalid point (the R-01 shape). CommonJS on purpose: the fake root
// has no package.json, so a .js file there loads as CJS.
const STUB_ENGINE = `const { readFileSync } = require('node:fs');
const BTC_XPUB = 'zpub6rNUNtxSa9Gxvm4Bdxf1MPMwrvkzwDx6vP96Hkzw3jiQKdg3fhXBStxjn12YixQB8h88B3RMSRscRstf9AEVaYr3MAqVBEWBDuEJU4PGaT9';
const ADDRESSES = {
  'btc:0': 'bc1qpsp72plnsqe6e2dvtsetxtww2cz36ztmfxghpd',
  'btc:1': 'bc1qm7td3gmpsddct487a54wqylml0t8q6np64k8za',
};
const [chain, index] = process.argv.slice(2);
const key = readFileSync(0, 'utf8').trim();
if (key !== BTC_XPUB) {
  console.error('not a valid secp256k1 point');
  process.exit(2);
}
const address = ADDRESSES[chain + ':' + index];
if (address === undefined) {
  console.error('unsupported chain');
  process.exit(2);
}
process.stdout.write(address + '\\n');
`;

// A fake repo root in tmpdir: the only thing in it is the stub engine
// at tools/hdwallet-gen/derive.js, so the templates' walk-up can only
// resolve to the stub — never to the real repo (which would need the
// engine installed). Returns { fakeRoot, cleanup }.
function fakeRepoRoot() {
  const fakeRoot = mkdtempSync(join(tmpdir(), 'bawa-f18-root-'));
  mkdirSync(join(fakeRoot, 'tools', 'hdwallet-gen'), { recursive: true });
  writeFileSync(
    join(fakeRoot, 'tools', 'hdwallet-gen', 'derive.js'),
    STUB_ENGINE,
    'utf8',
  );
  return fakeRoot;
}

describe('generate-templates (1E-F18)', () => {
  test('DERIVABLE_CHAINS agrees with derive.js ALLOWED_CHAINS minus btc-change', () => {
    // Parse both lists from source: neither file is importable (both
    // run as CLIs on import, and derive.mjs reads profile.json).
    const templateSrc = readFileSync(
      join(repoRoot, 'scripts', 'generate-templates', 'derive.mjs'),
      'utf8',
    );
    const derivableMatch = templateSrc.match(
      /const DERIVABLE_CHAINS = \[([\s\S]*?)\];/,
    );
    assert.ok(derivableMatch, 'DERIVABLE_CHAINS not found in derive.mjs');
    const derivable = [...derivableMatch[1].matchAll(/'([^']+)'/g)].map(
      (m) => m[1],
    );
    const engineSrc = readFileSync(
      join(repoRoot, 'tools', 'hdwallet-gen', 'derive.js'),
      'utf8',
    );
    const allowedMatch = engineSrc.match(
      /const ALLOWED_CHAINS = new Set\(\[([\s\S]*?)\]\);/,
    );
    assert.ok(allowedMatch, 'ALLOWED_CHAINS not found in derive.js');
    const allowed = [...allowedMatch[1].matchAll(/"([^"]+)"/g)].map(
      (m) => m[1],
    );
    assert.equal(
      new Set(derivable).size,
      derivable.length,
      'DERIVABLE_CHAINS has duplicates: ' + derivable.join(', '),
    );
    assert.ok(
      allowed.includes('btc-change'),
      'derive.js no longer lists btc-change; update the exclusion below',
    );
    // The template covers every engine chain except btc-change, which
    // is not a profile chain (it is a change-address derivation mode).
    assert.deepEqual(
      [...derivable].sort(),
      allowed.filter((c) => c !== 'btc-change').sort(),
      'DERIVABLE_CHAINS drifted from ALLOWED_CHAINS',
    );
  });

  test('templates resolve the repo tools from a project three levels deep', () => {
    // The old code joined '..', '..' from the project dir, so it only
    // worked at generated/<profile>/. A project three levels down
    // (generated/__deep__/x/y under the fake root) must still find the
    // tools by walking up — and its verify run must pass against the
    // stub engine.
    const out = join(generatedRoot, '__f18-deep__', 'x', 'y');
    const fakeRoot = fakeRepoRoot();
    try {
      const generated = runNode(
        ['scripts/generate-project.mjs', 'bitcoin-wallet', '--out', out],
        repoRoot,
      );
      assert.equal(generated.status, 0, generated.stderr);
      const deepOut = join(fakeRoot, 'generated', '__deep__', 'x', 'y');
      cpSync(out, deepOut, { recursive: true });
      const btcXpub =
        'zpub6rNUNtxSa9Gxvm4Bdxf1MPMwrvkzwDx6vP96Hkzw3jiQKdg3fhXBStxjn12YixQB8h88B3RMSRscRstf9AEVaYr3MAqVBEWBDuEJU4PGaT9';
      const derived = runNode(['derive.mjs', 'btc', btcXpub, '0'], deepOut);
      assert.equal(derived.status, 0, derived.stderr);
      assert.equal(
        derived.stdout.trim(),
        'bc1qpsp72plnsqe6e2dvtsetxtww2cz36ztmfxghpd',
      );
      const verified = runNode(['verify.mjs'], deepOut);
      assert.equal(verified.status, 0, verified.stdout + verified.stderr);
      assert.match(verified.stdout, /verify: 3\/3 checks passed/);
    } finally {
      rmSync(join(generatedRoot, '__f18-deep__'), {
        recursive: true,
        force: true,
      });
      rmSync(fakeRoot, { recursive: true, force: true });
    }
  });

  test('verify.mjs fails on zero fixture checks (sol-only profile)', () => {
    // A sol-only profile has no fixture in the template, so the old
    // verify.mjs ran zero per-chain checks and still exited 0 — a
    // vacuous pass. It must now fail with the reason named. (No
    // sol-only profile exists in the registry, so this is a hand-made
    // project dir, not a generated one.) The R-01 engine check still
    // runs against the stub, so the summary reads 1/1 — the failure
    // is the zero-fixture line, not a check failure.
    const fakeRoot = fakeRepoRoot();
    try {
      const out = join(fakeRoot, 'generated', '__f18-sol__');
      mkdirSync(out, { recursive: true });
      copyFileSync(
        join(repoRoot, 'scripts', 'generate-templates', 'verify.mjs'),
        join(out, 'verify.mjs'),
      );
      writeFileSync(
        join(out, 'profile.json'),
        JSON.stringify({ chains: ['sol'] }, null, 2) + '\n',
        'utf8',
      );
      const verified = runNode(['verify.mjs'], out);
      assert.equal(verified.status, 1, verified.stdout + verified.stderr);
      assert.match(verified.stdout, /verify: 1\/1 checks passed/);
      assert.match(verified.stdout, /no fixture checks ran/);
      assert.match(verified.stdout, /sol/);
    } finally {
      rmSync(fakeRoot, { recursive: true, force: true });
    }
  });

  test('templates fail clearly with no repo root above them', () => {
    // The walk-up must terminate at the filesystem root with a clear
    // message, not a spawn of a wrong path or a hang.
    const isolated = mkdtempSync(join(tmpdir(), 'bawa-f18-isolated-'));
    try {
      copyFileSync(
        join(repoRoot, 'scripts', 'generate-templates', 'derive.mjs'),
        join(isolated, 'derive.mjs'),
      );
      writeFileSync(
        join(isolated, 'profile.json'),
        JSON.stringify({ chains: ['btc'] }, null, 2) + '\n',
        'utf8',
      );
      const run = runNode(
        [
          'derive.mjs',
          'btc',
          'zpub6rNUNtxSa9Gxvm4Bdxf1MPMwrvkzwDx6vP96Hkzw3jiQKdg3fhXBStxjn12YixQB8h88B3RMSRscRstf9AEVaYr3MAqVBEWBDuEJU4PGaT9',
          '0',
        ],
        isolated,
      );
      assert.notEqual(run.status, 0);
      assert.match(run.stderr, /could not locate the repo tools/);
    } finally {
      rmSync(isolated, { recursive: true, force: true });
    }
  });
});
