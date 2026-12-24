// scripts/build-wallet.test.mjs — tests for the PR2 Lane C wiring: the
// planner gate in scripts/build-wallet.mjs and the classifyRequest
// chain check behind it; plus the W-04 palette-audit path fix and the
// W-14 report-verdict fix (2026-11-30).
// Run: node scripts/build-wallet.test.mjs
// Plain node:test; no dependencies. The CLI runs below never generate:
// rejections exit before generation, and the valid-request runs stop at
// the BUILD_WALLET_STOP_AFTER_PLAN test hook. The generate step itself
// is exercised directly (fast file copy, no npm/gradle) in the last tests.

import test from 'node:test';
import assert from 'node:assert/strict';
import { spawnSync } from 'node:child_process';
import { existsSync, cpSync, mkdirSync, mkdtempSync, readFileSync, rmdirSync, rmSync, writeFileSync } from 'node:fs';
import { tmpdir } from 'node:os';
import { dirname, join } from 'node:path';
import { fileURLToPath } from 'node:url';
import { computeVerification } from './build-verdict.mjs';
import { planFromNaturalLanguage } from './plan-build.mjs';
import { extractChains } from './classify-request.mjs';

const REPO_ROOT = join(dirname(fileURLToPath(import.meta.url)), '..');
const REGISTRY_DIR = join(REPO_ROOT, 'registry');
const BUILD_WALLET = join(REPO_ROOT, 'scripts', 'build-wallet.mjs');
const GENERATE_PROJECT = join(
  REPO_ROOT,
  'scripts',
  'generate-project.mjs',
);
const GENERATED_WEB = join(REPO_ROOT, 'generated', 'web-wallet');

function makeTempDir(t) {
  const dir = mkdtempSync(join(tmpdir(), 'bawa-build-wallet-'));
  t.after(() => rmSync(dir, { recursive: true, force: true }));
  return dir;
}

function runBuild(t, request, extraEnv = {}) {
  const dir = makeTempDir(t);
  const reportPath = join(dir, 'report.json');
  const result = spawnSync(
    process.execPath,
    [BUILD_WALLET, request, '--out', reportPath],
    {
      cwd: REPO_ROOT,
      env: { ...process.env, ...extraEnv },
      encoding: 'utf8',
      timeout: 60_000,
    },
  );
  return { result, reportPath };
}

function readReport(reportPath) {
  assert.ok(existsSync(reportPath), `expected a report at ${reportPath}`);
  return JSON.parse(readFileSync(reportPath, 'utf8'));
}

function assertNoGeneratedOutput() {
  assert.equal(
    existsSync(GENERATED_WEB),
    false,
    'no generated/web-wallet output must be created',
  );
}

test('Solana web-wallet request exits 2 with a rejection naming sol + web-wallet, and generates nothing', (t) => {
  assert.equal(
    existsSync(GENERATED_WEB),
    false,
    'generated/web-wallet must not exist before this test; remove it to run it',
  );
  const { result, reportPath } = runBuild(t, 'Build a web wallet for Solana');
  assert.equal(
    result.status,
    2,
    `stdout:\n${result.stdout}\nstderr:\n${result.stderr}`,
  );
  assert.match(result.stdout, /build-wallet: (UNCLASSIFIABLE|PLAN REJECTED)/);
  const report = readReport(reportPath);
  // Either layer may fire: the classifier's unclassifiable reason, or
  // the planner's CHAIN_NOT_SUPPORTED error. Both name the chain and
  // the profile. The classifier names the chain by its normalised
  // registry id ('sol', not 'solana' — pinned in
  // tests/classifier.test.mjs:471,532), so match the quoted id.
  const rejectionText = JSON.stringify(
    report.classificationFailure ?? report.planRejection ?? {},
  );
  assert.match(rejectionText, /'sol'/);
  assert.match(rejectionText, /web-wallet/);
  assert.equal(report.generatedPath, null);
  assert.deepEqual(report.generatedFiles, []);
  assertNoGeneratedOutput();
});

test('Cosmos web-wallet request exits 2 with a rejection naming cosmos + web-wallet, and generates nothing', (t) => {
  assert.equal(
    existsSync(GENERATED_WEB),
    false,
    'generated/web-wallet must not exist before this test; remove it to run it',
  );
  const { result, reportPath } = runBuild(t, 'Build a web wallet for Cosmos');
  assert.equal(
    result.status,
    2,
    `stdout:\n${result.stdout}\nstderr:\n${result.stderr}`,
  );
  assert.match(result.stdout, /build-wallet: (UNCLASSIFIABLE|PLAN REJECTED)/);
  const report = readReport(reportPath);
  const rejectionText = JSON.stringify(
    report.classificationFailure ?? report.planRejection ?? {},
  );
  assert.match(rejectionText, /cosmos/);
  assert.match(rejectionText, /web-wallet/);
  assert.equal(report.generatedPath, null);
  assert.deepEqual(report.generatedFiles, []);
  assertNoGeneratedOutput();
});

test('the planner gate itself rejects Solana on web-wallet with CHAIN_NOT_SUPPORTED', () => {
  const result = planFromNaturalLanguage(
    'web-wallet',
    ['solana'],
    ['create'],
    'opt-in-read-only',
    'disabled',
    REGISTRY_DIR,
  );
  assert.equal(result.ok, false, JSON.stringify(result));
  assert.ok(
    result.errors.some((e) => e.code === 'CHAIN_NOT_SUPPORTED'),
    JSON.stringify(result.errors),
  );
});

test('a valid request passes the planner gate (Bitcoin web wallet)', (t) => {
  assert.equal(
    existsSync(GENERATED_WEB),
    false,
    'generated/web-wallet must not exist before this test; remove it to run it',
  );
  const { result } = runBuild(t, 'Build a web wallet for Bitcoin', {
    BUILD_WALLET_STOP_AFTER_PLAN: '1',
  });
  assert.equal(
    result.status,
    0,
    `stdout:\n${result.stdout}\nstderr:\n${result.stderr}`,
  );
  assert.match(result.stdout, /build-wallet: PLAN OK web-wallet btc/);
  // The test hook stops before generation: the gate passed, nothing
  // was generated.
  assertNoGeneratedOutput();
});

test('a valid request naming no chain passes the gate (profile chains, incl. TON)', (t) => {
  const { result } = runBuild(t, 'Build a web wallet', {
    BUILD_WALLET_STOP_AFTER_PLAN: '1',
  });
  assert.equal(
    result.status,
    0,
    `stdout:\n${result.stdout}\nstderr:\n${result.stderr}`,
  );
  assert.match(result.stdout, /build-wallet: PLAN OK web-wallet btc,eth,trx,ton/);
  assertNoGeneratedOutput();
});

test('a swap request is NOT refused (B-5: the web wallet ships swaps via LI.FI + STON.fi)', (t) => {
  const { result } = runBuild(t, 'Swap 0.1 ETH for USDC on the web wallet', {
    BUILD_WALLET_STOP_AFTER_PLAN: '1',
  });
  assert.equal(
    result.status,
    0,
    `stdout:\n${result.stdout}\nstderr:\n${result.stderr}`,
  );
  assert.match(result.stdout, /build-wallet: PLAN OK web-wallet eth/);
  assertNoGeneratedOutput();
});

test('extractChains names Hyperliquid instead of silently dropping it (B5)', () => {
  assert.deepEqual(extractChains('build a web wallet for hyperliquid'), [
    'hyperliquid',
  ]);
  assert.deepEqual(extractChains('build a hyperevm wallet'), ['hyperevm']);
});

test('generation itself still runs for the gated profile (generate-project, no npm/gradle)', (t) => {
  // generate-project refuses to write outside generated/ (F-23
  // containment), so the output goes to a gitignored generated/ dir
  // that this test removes afterwards.
  const out = join(REPO_ROOT, 'generated', 'build-wallet-test-web');
  assert.equal(
    existsSync(out),
    false,
    'generated/build-wallet-test-web must not exist before this test; remove it to run it',
  );
  t.after(() => {
    rmSync(out, { recursive: true, force: true });
    // Remove the parent too when it is left empty, so the test leaves
    // no trace behind (generated/ itself is gitignored, but an empty
    // dir is still litter).
    try {
      rmdirSync(join(REPO_ROOT, 'generated'));
    } catch {
      // Non-empty: another run owns the remaining output; leave it.
    }
  });
  const result = spawnSync(
    process.execPath,
    [GENERATE_PROJECT, 'web-wallet', '--out', out, '--force'],
    {
      cwd: REPO_ROOT,
      encoding: 'utf8',
      timeout: 60_000,
    },
  );
  assert.equal(
    result.status,
    0,
    `stdout:\n${result.stdout}\nstderr:\n${result.stderr}`,
  );
  assert.ok(existsSync(join(out, 'profile.json')));
  assert.ok(existsSync(join(out, 'README.md')));
  // B6: the generated project keeps the safe install settings and
  // nothing else from the starter .npmrc.
  assert.equal(
    readFileSync(join(out, '.npmrc'), 'utf8'),
    'engine-strict=true\nignore-scripts=true\n',
  );
});

test('palette-audit in a generated web-wallet audits the generated dist, not the repo dist (W-04)', (t) => {
  // W-04: palette-audit.mjs resolved distDir from the repo root, so a
  // generated copy audited <repo>/apps/web/dist (ENOENT on a clean
  // checkout, where it was never built) instead of its own dist.
  // Generate into generated/ (containment, like the test above), seed
  // the GENERATED dist, and run the COPIED script — with no
  // apps/web/dist present, so a wrong-path audit cannot pass by
  // accident against the repo's own build output.
  assert.equal(
    existsSync(join(REPO_ROOT, 'apps', 'web', 'dist')),
    false,
    'apps/web/dist must not exist before this test; remove it to run it',
  );
  const out = join(REPO_ROOT, 'generated', 'build-wallet-test-w04');
  assert.equal(
    existsSync(out),
    false,
    'generated/build-wallet-test-w04 must not exist before this test; remove it to run it',
  );
  t.after(() => {
    rmSync(out, { recursive: true, force: true });
    try {
      rmdirSync(join(REPO_ROOT, 'generated'));
    } catch {
      // Non-empty: another run owns the remaining output; leave it.
    }
  });
  const generated = spawnSync(
    process.execPath,
    [GENERATE_PROJECT, 'web-wallet', '--out', out, '--force'],
    {
      cwd: REPO_ROOT,
      encoding: 'utf8',
      timeout: 60_000,
    },
  );
  assert.equal(
    generated.status,
    0,
    `stdout:\n${generated.stdout}\nstderr:\n${generated.stderr}`,
  );
  const audit = join(out, 'scripts', 'palette-audit.mjs');
  assert.ok(existsSync(audit), 'generated copy must include scripts/palette-audit.mjs');
  const distDir = join(out, 'dist');
  mkdirSync(distDir, { recursive: true });
  // An offending literal in the GENERATED dist: the audit must see it
  // and fail naming it. Pre-fix it failed with ENOENT on the repo's
  // apps/web/dist (or passed against the wrong dist when one existed).
  writeFileSync(
    join(distDir, 'index.html'),
    '<html><body style="color:#FF0000">x</body></html>',
    'utf8',
  );
  const bad = spawnSync(process.execPath, [audit], {
    cwd: out,
    encoding: 'utf8',
    timeout: 60_000,
  });
  assert.equal(
    bad.status,
    1,
    `stdout:\n${bad.stdout}\nstderr:\n${bad.stderr}`,
  );
  assert.match(bad.stderr, /dist\/index\.html: "#FF0000"/);
  // Approved-only content in the GENERATED dist passes, and the
  // report counts the generated dist's files (1), not the repo's.
  writeFileSync(
    join(distDir, 'index.html'),
    '<html><body style="color:#FFFDF7">x</body></html>',
    'utf8',
  );
  const good = spawnSync(process.execPath, [audit], {
    cwd: out,
    encoding: 'utf8',
    timeout: 60_000,
  });
  assert.equal(
    good.status,
    0,
    `stdout:\n${good.stdout}\nstderr:\n${good.stderr}`,
  );
  assert.match(good.stdout, /Palette audit passed: 1 files scanned/);
});

test('a failed build step produces a non-VERIFIED verdict (W-14)', () => {
  // The exact report shape from the audit's W-04 run: build FAILED,
  // test NOT-RUN, yet the report said STARTER_IMPLEMENTED_AND_VERIFIED
  // because the verdict was copied verbatim from the profile status.
  const steps = [
    { step: 'generate', platform: 'web', status: 'VERIFIED' },
    { step: 'setup', platform: 'web', status: 'VERIFIED' },
    { step: 'build', platform: 'web', status: 'FAILED' },
    { step: 'test', platform: 'web', status: 'NOT-RUN' },
  ];
  assert.equal(
    computeVerification(steps, 'STARTER_IMPLEMENTED_AND_VERIFIED'),
    'UNVERIFIED',
  );
});

test('the verdict keeps the profile status only when every step passed (W-14)', () => {
  const allVerified = [
    { step: 'generate', platform: 'web', status: 'VERIFIED' },
    { step: 'setup', platform: 'web', status: 'VERIFIED' },
    { step: 'build', platform: 'web', status: 'VERIFIED' },
    { step: 'test', platform: 'web', status: 'VERIFIED' },
  ];
  assert.equal(
    computeVerification(allVerified, 'STARTER_IMPLEMENTED_AND_VERIFIED'),
    'STARTER_IMPLEMENTED_AND_VERIFIED',
  );
  assert.equal(
    computeVerification(allVerified, 'DOCUMENTED_NOT_TESTED'),
    'DOCUMENTED_NOT_TESTED',
  );
});

test('a SKIPPED step or an empty step list is UNVERIFIED (W-14)', () => {
  assert.equal(
    computeVerification(
      [{ step: 'setup', platform: 'android', status: 'SKIPPED' }],
      'STARTER_IMPLEMENTED_AND_VERIFIED',
    ),
    'UNVERIFIED',
  );
  assert.equal(
    computeVerification([], 'STARTER_IMPLEMENTED_AND_VERIFIED'),
    'UNVERIFIED',
  );
});

test('1E-F20: a generate failure before mkdirSync still writes the FAILED report', (t) => {
  // The generate step spawns scripts/generate-project.mjs; if it fails
  // before creating the output directory, the report writer used to
  // throw ENOENT out of listFiles and no JSON report was written at
  // all. The scratch tree below is a copy of this repo with the
  // generator replaced by a stub that exits 1 immediately (a pre-mkdir
  // failure), so the generated directory never exists — the run must
  // still write its report, with an empty file listing and the
  // generate step FAILED. (A scripts/+registry-only copy is not
  // enough: the registry validation also reads tools/ and ai/.)
  const scratch = mkdtempSync(join(tmpdir(), 'bawa-f20-scratch-'));
  t.after(() => rmSync(scratch, { recursive: true, force: true }));
  cpSync(REPO_ROOT, scratch, {
    recursive: true,
    filter: (src) => {
      const rel = src.slice(REPO_ROOT.length + 1);
      if (rel === '') return true;
      // Any segment, not just the top one: apps/web/node_modules
      // and tools/hdwallet-gen/node_modules must both stay out (the
      // scratch tree lives on a small tmpfs).
      const parts = rel.split('/');
      return !parts.some((part) =>
        ['.git', 'node_modules', 'generated', 'reports'].includes(part),
      );
    },
  });
  writeFileSync(
    join(scratch, 'scripts', 'generate-project.mjs'),
    'process.exit(1);\n',
    'utf8',
  );
  const dir = makeTempDir(t);
  const reportPath = join(dir, 'report.json');
  const result = spawnSync(
    process.execPath,
    [join(scratch, 'scripts', 'build-wallet.mjs'), 'Build a Bitcoin wallet', '--out', reportPath],
    { cwd: scratch, encoding: 'utf8', timeout: 60_000 },
  );
  assert.equal(
    result.status,
    1,
    `stdout:\n${result.stdout}\nstderr:\n${result.stderr}`,
  );
  assert.doesNotMatch(result.stderr, /ENOENT/);
  const report = readReport(reportPath);
  assert.deepEqual(report.generatedFiles, []);
  assert.equal(report.steps[0].step, 'generate');
  assert.equal(report.steps[0].status, 'FAILED');
  assert.equal(report.verification, 'UNVERIFIED');
});
