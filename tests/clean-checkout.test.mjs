import { after, before, test } from 'node:test';
import assert from 'node:assert/strict';
import { spawnSync } from 'node:child_process';
import fs from 'node:fs';
import { tmpdir } from 'node:os';
import { join, relative, sep } from 'node:path';
import { fileURLToPath } from 'node:url';

// Slow end-to-end tests: npm install and Gradle builds.
// Run standalone: node --test tests/clean-checkout.test.mjs
// These tests are not part of the fast test:all gate.

const repositoryRoot = fileURLToPath(new URL('../', import.meta.url));
const excludedDirectories = [
  'apps/web/dist',
  'apps/android/app/build',
  'apps/android/.gradle',
  'reports',
];

let temporaryRoot;
let checkout;

function includeInCheckout(source) {
  const parts = relative(repositoryRoot, source).split(sep);

  // This also excludes apps/web/node_modules and any nested node_modules.
  if (parts.includes('node_modules') || parts.includes('.git')) {
    return false;
  }

  const relativePath = parts.join('/');
  return !relativePath.endsWith('.log') &&
    !excludedDirectories.some(directory =>
      relativePath === directory || relativePath.startsWith(`${directory}/`)
    );
}

before(() => {
  temporaryRoot = fs.mkdtempSync(join(tmpdir(), 'bawa-clean-checkout-'));
  checkout = join(temporaryRoot, 'checkout');
  fs.cpSync(repositoryRoot, checkout, {
    recursive: true,
    filter: includeInCheckout,
  });
});

after(() => {
  if (temporaryRoot) {
    fs.rmSync(temporaryRoot, { recursive: true, force: true });
  }
});

function runRequest(request, reportName, envOverrides = {}) {
  const reportPath = join(temporaryRoot, reportName);
  assert.equal(fs.existsSync(reportPath), false, 'Report path must be fresh');

  const result = spawnSync(
    process.execPath,
    ['scripts/build-wallet.mjs', request, '--out', reportPath],
    {
      cwd: checkout,
      env: { ...process.env, ...envOverrides },
      encoding: 'utf8',
      timeout: 600000,
      maxBuffer: 16 * 1024 * 1024,
    },
  );

  const output = `stdout:\n${result.stdout ?? ''}\nstderr:\n${result.stderr ?? ''}`;
  assert.ifError(result.error);
  assert.equal(result.signal, null, output);

  return { result, reportPath, output };
}

function readReport(reportPath) {
  assert.ok(fs.existsSync(reportPath), `Expected report at ${reportPath}`);
  return JSON.parse(fs.readFileSync(reportPath, 'utf8'));
}

function recordedSteps(report) {
  assert.ok(Array.isArray(report.steps), 'Expected report.steps to be an array');
  assert.ok(report.steps.length > 0, 'Expected recorded workflow steps');
  return report.steps;
}

function assertEveryStepVerified(report) {
  for (const step of recordedSteps(report)) {
    assert.equal(
      step.status,
      'VERIFIED',
      `Unexpected step result: ${JSON.stringify(step)}`,
    );
  }
}

test('web wallet request verifies from a clean checkout', () => {
  const { result, reportPath, output } = runRequest(
    'Create a Web wallet',
    'web-report.json',
  );

  assert.equal(result.status, 0, output);
  const report = readReport(reportPath);
  assert.equal(report.profile, 'web-wallet');
  assert.deepEqual(report.platforms, ['web']);
  assertEveryStepVerified(report);
});

test('android wallet request generates from a clean checkout (merged app)', () => {
  // Android merge (2026-12-24): apps/android is the full Bawa Android
  // wallet with on-device creation, so the one-prompt builder no
  // longer plan-rejects Android create (the starter-era rejection is
  // retired). It generates the apps/android copy and then needs
  // JAVA_HOME/ANDROID_HOME for the Gradle verify steps. This test
  // strips both so the outcome is deterministic on any runner: the
  // generate step must verify, setup must report SKIPPED with the
  // reason named, and the verdict must stay UNVERIFIED — the Gradle
  // gate itself is proven by the CI android job and the build
  // machine, not by this clean-checkout test.
  const { result, reportPath, output } = runRequest(
    'Create an Android wallet',
    'android-report.json',
    { JAVA_HOME: '', ANDROID_HOME: '' },
  );

  assert.equal(result.status, 1, output);
  const report = readReport(reportPath);
  assert.equal(report.profile, 'android-wallet');
  assert.deepEqual(report.platforms, ['android']);
  assert.equal(report.planRejection, undefined);
  const steps = Object.fromEntries(
    recordedSteps(report).map((step) => [step.step, step]),
  );
  assert.equal(steps.generate.status, 'VERIFIED', JSON.stringify(steps));
  assert.equal(steps.setup.status, 'SKIPPED', JSON.stringify(steps));
  assert.match(steps.setup.reason, /JAVA_HOME or ANDROID_HOME is unset/);
  assert.equal(steps.build.status, 'NOT-RUN', JSON.stringify(steps));
  assert.equal(steps.test.status, 'NOT-RUN', JSON.stringify(steps));
  assert.equal(report.verification, 'UNVERIFIED');
  assert.ok(
    report.generatedFiles.includes('app/src/main/AndroidManifest.xml'),
    'generated Android project must contain the app manifest',
  );
});

test('an unclassifiable request fails cleanly with a JSON report', () => {
  const { result, reportPath, output } = runRequest(
    'What is the weather?',
    'unclassifiable-report.json',
  );

  // F-20: an unclassifiable request gets a JSON report with the failure
  // reason (not bare stderr), exit 2.
  assert.equal(result.status, 2, output);
  const report = readReport(reportPath);
  assert.equal(report.profile, null);
  assert.equal(report.classificationFailure, 'cannot classify request');
});
