#!/usr/bin/env node
// quality-gates.mjs — the repo quality-gates runner (run locally and
// by the CI quality-gates job).
//
// Usage: node scripts/quality-gates.mjs [--skip-android]
// (Node >=22 <23 is required; the web suite has pre-existing failures
// on Node 24.) Runs each gate in turn — web typecheck / tests / build,
// root tests, engine + registry + mainnet suites, Android unit tests,
// secret-scan, lockfile pins — and prints one line per gate plus the
// verdict from ./gate-verdict.mjs (OK / OK with skips / INCOMPLETE /
// FAILED). The npm/pip audit and SAST (bandit/ruff) scans are
// report-only: they print a count and never fail the gate. Exit 0 only
// when nothing failed; --skip-android is the one
// intentional skip. A gate whose evidence was never produced reports
// INCOMPLETE, never a silent OK.

import { spawnSync } from 'node:child_process';
import { readdirSync } from 'node:fs';
import { dirname, join, resolve } from 'node:path';
import { fileURLToPath } from 'node:url';
import { secretScan } from './secret-scan.mjs';
import { lockfiles } from './check-lockfiles.mjs';
import { verdict } from './gate-verdict.mjs';

const root = resolve(dirname(fileURLToPath(import.meta.url)), '..');
const args = process.argv.slice(2);
if (args.some(arg => arg !== '--skip-android')) {
  console.error('Usage: node scripts/quality-gates.mjs [--skip-android]');
  process.exit(1);
}

// Phase 4, F-11: this script shells out to bare `npm` — the ambient
// Node is the toolchain. Fail fast unless it is Node 22, the pinned
// major (the web suite has pre-existing failures on Node 24). The
// same guard is duplicated inline in scripts/build-wallet.mjs and
// scripts/build-platforms.mjs — same regex form, keep all three in
// sync. (scripts/setup.mjs used to carry it; that script was removed
// 2026-12-02 as dead code, and the guard now lives only in these
// three callers — 1E-F19.)
const nodeVersion = /^v(\d+)\.(\d+)\.(\d+)(?:[-+].*)?$/.exec(process.version);
const nodeMajor = nodeVersion ? Number(nodeVersion[1]) : NaN;
if (!(nodeMajor >= 22 && nodeMajor < 23)) {
  console.error(`quality-gates: Node.js ${process.version} — Node >=22 <23 is required (this script shells out to npm; the web suite has pre-existing failures on Node 24)`);
  process.exit(1);
}

let failures = 0;
const skipped = [];

// F-41: skips are tracked so the verdict can say so. report() records
// FAILs in `failures` and SKIPs in `skipped`.
function report(name, status, detail = '') {
  if (status === 'FAIL') failures += 1;
  if (status === 'SKIP') skipped.push(name);
  console.log(`${name}: ${status}${detail ? ` (${detail})` : ''}`);
}

function check(name, work) {
  try {
    report(name, work() ? 'PASS' : 'FAIL');
  } catch (error) {
    // Phase 4, F-11: surface the underlying error — a bare
    // 'check could not be completed' hid which gate broke and why,
    // so a failing gate looked identical to every other failing gate.
    report(name, 'FAIL', error instanceof Error ? error.message : String(error));
  }
}

function runCommand(name, executable, commandArgs, cwd = root) {
  check(name, () => {
    const result = spawnSync(executable, commandArgs, { cwd, stdio: 'inherit' });
    if (result.error) console.error(`  ${name}: command could not be started: ${result.error.message}`);
    return !result.error && result.status === 0 && !result.signal;
  });
}

function reportOnlyScan(name, executable, commandArgs, cwd, summarize) {
  const result = spawnSync(executable, commandArgs, { cwd, stdio: 'pipe', encoding: 'utf8' });
  if (result.error) {
    report(name, 'SKIP', 'tool not available');
    return;
  }
  try {
    report(name, 'REPORT', summarize(result.stdout));
  } catch {
    report(name, 'REPORT', 'unparsed output');
  }
}

// The lockfile pin check runs FIRST (T44-F5): it used to run last,
// after `npm ci` had already installed — and the suites had already
// executed — whatever a tampered lockfile said. A wrong pin, a
// non-registry resolved URL or a missing integrity hash must fail the
// run before any dependency code is installed or run.
check('lockfiles', () => lockfiles(root));

// The engine-dependent gates (negative-inputs shells out to derive.js /
// compare.js; the engine suite needs the tools) require the
// tools/hdwallet-gen dependencies installed. F-24: run npm ci
// unconditionally — a partial/corrupt/wrong-version wallet-core dir must
// not skip the install and get VERIFIED. Runs first: negative-inputs
// failed in a fresh clone when this setup ran after it.
const engineDir = join(root, 'tools', 'hdwallet-gen');
runCommand('engine-setup', 'npm', ['ci', '--no-audit', '--no-fund'], engineDir);

// The registry/root suites need the web toolchain and a built dist:
// the F-01 capability-drift test loads typescript from
// apps/web/node_modules and the palette-audit test scans
// apps/web/dist. Both used to run before web-setup/web-build, so a
// fresh CI checkout failed them while a developer tree passed
// (CI run 48851317367). Install and build first; typecheck and the
// web suite stay after the root suite below.
const web = join(root, 'apps/web');
// F-24: run npm ci unconditionally (same reason as engine-setup).
runCommand('web-setup', 'npm', ['ci', '--no-audit', '--no-fund'], web);
runCommand('web-build', 'npm', ['run', 'build'], web);
runCommand('registry-validate', process.execPath, ['scripts/validate-registry.mjs']);
runCommand('registry-tests', process.execPath, ['--test', 'tests/registry.test.mjs']);
// T01: register-row regression tests (M-05/M-06/M-07/M-09 guide claims).
runCommand('register-t01-tests', process.execPath, ['--test', 'tests/register-t01.test.mjs']);
runCommand('negative-inputs', process.execPath, ['--test', 'tests/negative-inputs.test.mjs']);
runCommand('engine-suite', process.execPath, ['--test', 'test/smoke.test.js']);
runCommand('phase9-tests', process.execPath, ['--test', 'tests/chain-fixtures.test.mjs', 'tests/mainnet-derivation-vectors.test.mjs', 'tests/failure-modes.test.mjs', 'tests/stale-data.test.mjs', 'tests/secrets-dir.test.mjs', 'tests/mainnet-guards.test.mjs', 'tests/mainnet-unsigned-tx.test.mjs', 'tests/mainnet-signing.test.mjs', 'tests/publish-lock.test.mjs', 'tests/lockfiles.test.mjs', 'tests/secret-scan.test.mjs']);
runCommand('mainnet-fees-tests', process.execPath, ['--test', 'tests/mainnet-fees.test.mjs']);

// Phase 4, F-06: the full root suite. The individual gates above
// cover only a subset of tests/ — a new test file would run nowhere
// unless someone remembered to add it — so this gate enumerates the
// directory and runs every *.test.mjs file. It is the completeness
// backstop for the per-area gates, not a replacement for them.
const rootTestFiles = readdirSync(join(root, 'tests'))
  .filter((file) => file.endsWith('.test.mjs'))
  .sort()
  .map((file) => join('tests', file));
runCommand('root-suite', process.execPath, ['--test', ...rootTestFiles]);

runCommand('web-typecheck', 'npm', ['run', 'typecheck'], web);
runCommand('web-tests', 'npm', ['test'], web);

if (args.includes('--skip-android')) {
  report('android-tests', 'SKIP', 'requested with --skip-android');
} else if (!process.env.JAVA_HOME || !process.env.ANDROID_HOME) {
  const missingVars = ['JAVA_HOME', 'ANDROID_HOME'].filter((name) => !process.env[name]);
  report(
    'android-tests',
    'FAIL',
    `Unset environment variables: ${missingVars.join(', ')}; JDK 17 and SDK platform 35 required`,
  );
} else {
  // A configured toolchain must pass: never turn Gradle failures into skips.
  runCommand('android-tests', './gradlew', ['testDebugUnitTest'], join(root, 'apps/android'));
}

check('secret-scan', () => secretScan(root));

// R02-F10: these scans are report-only until pre-existing findings are addressed:
// R03's secret-scan findings, ecdsa PYSEC-2026-1325 (no fix version), and bandit's
// test-file issues. Promoting any step to a hard gate is a separate decision.
reportOnlyScan('audit-npm-engine', 'npm', ['audit', '--omit=dev', '--json'], engineDir, (out) => `${JSON.parse(out).metadata.vulnerabilities.total} vulnerabilities`);
reportOnlyScan('audit-npm-web', 'npm', ['audit', '--json'], web, (out) => `${JSON.parse(out).metadata.vulnerabilities.total} vulnerabilities`);
reportOnlyScan('audit-pip', 'pip-audit', ['--format', 'json', '-r', 'requirements.txt'], root, (out) => `${JSON.parse(out).dependencies.reduce((n, d) => n + d.vulns.length, 0)} vulnerabilities`);
reportOnlyScan('sast-bandit', 'bandit', ['-r', 'tools', 'test', '-f', 'json'], root, (out) => `${JSON.parse(out).results.length} findings`);
reportOnlyScan('sast-ruff', 'ruff', ['check', '--select', 'S', 'tools', 'test', '--output-format', 'json'], root, (out) => `${JSON.parse(out).length} findings`);

// F-41: the verdict names skips. 'quality-gates: OK' only with no
// failures AND no skips; exit 0 is preserved for intentional
// --skip-android.
console.log(verdict(failures, skipped));
process.exitCode = failures === 0 ? 0 : 1;
