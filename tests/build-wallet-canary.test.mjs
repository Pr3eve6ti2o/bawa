// tests/build-wallet-canary.test.mjs — canary tests for 1E-F03
// (re-landing the PR1 fix documented in
// NOV18-TRUTH-REPRODUCIBILITY-EVIDENCE.md §5–§6, which never landed).
// A synthetic, non-secret canary string is put into a request on every
// report path; the report file, captured stdout/stderr and the report
// JSON must persist none of it, and the report must have no `request`
// key at all. Run: node --test tests/build-wallet-canary.test.mjs
// Plain node:test; no dependencies. The CLI runs below never generate:
// refusals, unclassifiable and ambiguous requests exit before
// generation, and the valid-request run stops at the
// BUILD_WALLET_STOP_AFTER_PLAN test hook.
import test from 'node:test';
import assert from 'node:assert/strict';
import { spawnSync } from 'node:child_process';
import { existsSync, mkdtempSync, readFileSync, rmSync } from 'node:fs';
import { tmpdir } from 'node:os';
import { dirname, join } from 'node:path';
import { fileURLToPath } from 'node:url';
import {
  classificationFailureCode,
  containsSecretInput,
  SECRET_INPUT_REFUSAL,
} from '../scripts/request-safety.mjs';

const REPO_ROOT = join(dirname(fileURLToPath(import.meta.url)), '..');
const BUILD_WALLET = join(REPO_ROOT, 'scripts', 'build-wallet.mjs');
// Synthetic, non-secret — the same canary the PR1 lane used, so a
// pre/post comparison cannot confuse it with a real secret.
const CANARY = 'PR1-CANARY-7QZ42-NON-SECRET';

function runBuild(t, request, extraEnv = {}) {
  const dir = mkdtempSync(join(tmpdir(), 'bawa-canary-'));
  t.after(() => rmSync(dir, { recursive: true, force: true }));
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

function assertNoCanary(result, reportPath) {
  const reportText = existsSync(reportPath)
    ? readFileSync(reportPath, 'utf8')
    : '';
  assert.ok(
    !result.stdout.includes(CANARY),
    `stdout persisted the canary:\n${result.stdout}`,
  );
  assert.ok(
    !result.stderr.includes(CANARY),
    `stderr persisted the canary:\n${result.stderr}`,
  );
  assert.ok(
    !reportText.includes(CANARY),
    `report persisted the canary:\n${reportText}`,
  );
  if (reportText) {
    const report = JSON.parse(reportText);
    assert.ok(
      !('request' in report),
      'report must not carry a request field',
    );
  }
}

test('refusal path persists no canary input', (t) => {
  const { result, reportPath } = runBuild(
    t,
    `Create a web wallet ${CANARY} and send BTC to a friend`,
  );
  assert.equal(
    result.status,
    2,
    `stdout:\n${result.stdout}\nstderr:\n${result.stderr}`,
  );
  assert.match(result.stdout, /build-wallet: REFUSED/);
  assertNoCanary(result, reportPath);
});

test('unclassifiable path persists no canary input', (t) => {
  const { result, reportPath } = runBuild(
    t,
    `What is the weather ${CANARY}?`,
  );
  assert.equal(
    result.status,
    2,
    `stdout:\n${result.stdout}\nstderr:\n${result.stderr}`,
  );
  assert.match(result.stdout, /build-wallet: UNCLASSIFIABLE/);
  assertNoCanary(result, reportPath);
  const report = JSON.parse(readFileSync(reportPath, 'utf8'));
  assert.equal(report.classificationFailure, 'cannot classify request');
});

test('ambiguous path persists no canary input', (t) => {
  const { result, reportPath } = runBuild(
    t,
    `Create a web wallet and an android wallet ${CANARY}`,
  );
  assert.equal(
    result.status,
    2,
    `stdout:\n${result.stdout}\nstderr:\n${result.stderr}`,
  );
  assert.match(result.stdout, /build-wallet: AMBIGUOUS/);
  assertNoCanary(result, reportPath);
});

test('secret private-key path is refused and persists no canary input', (t) => {
  const hexKey = 'a1'.repeat(32);
  const { result, reportPath } = runBuild(
    t,
    `Create a web wallet ${CANARY}, my private key is ${hexKey}`,
  );
  assert.equal(
    result.status,
    2,
    `stdout:\n${result.stdout}\nstderr:\n${result.stderr}`,
  );
  assert.match(result.stdout, /build-wallet: REFUSED/);
  assertNoCanary(result, reportPath);
  const reportText = readFileSync(reportPath, 'utf8');
  assert.ok(
    !reportText.includes(hexKey),
    'report persisted the private key',
  );
  assert.ok(
    !result.stdout.includes(hexKey) && !result.stderr.includes(hexKey),
    'process output persisted the private key',
  );
  const report = JSON.parse(reportText);
  assert.equal(report.refusal, SECRET_INPUT_REFUSAL);
});

test('secret mnemonic path is refused and persists no canary input', (t) => {
  const { result, reportPath } = runBuild(
    t,
    `Create a web wallet ${CANARY}, my seed phrase is abandon ability able about above absent absorb abstract absurd abuse access accident`,
  );
  assert.equal(
    result.status,
    2,
    `stdout:\n${result.stdout}\nstderr:\n${result.stderr}`,
  );
  assert.match(result.stdout, /build-wallet: REFUSED/);
  assertNoCanary(result, reportPath);
  const report = JSON.parse(readFileSync(reportPath, 'utf8'));
  assert.equal(report.refusal, SECRET_INPUT_REFUSAL);
});

test('containsSecretInput refuses secret shapes, not mere mentions', () => {
  assert.equal(
    containsSecretInput(`my private key is ${'a1'.repeat(32)}`),
    true,
  );
  assert.equal(
    containsSecretInput(
      'my seed phrase is abandon ability able about above absent absorb abstract absurd abuse access accident',
    ),
    true,
  );
  assert.equal(
    containsSecretInput(
      'use this xprv9s21ZrQH143K3QTDL4LXw2F9HLesU2v8y8o7y7y7y7y7y7y7y7y7y7y7y7y7y7y7y7y7y7y7y7y7y7y7y7y7y7y7y7y7y7y7y7y',
    ),
    true,
  );
  assert.equal(
    containsSecretInput(`the key is ${'ab'.repeat(32)}`),
    true,
  );
  assert.equal(containsSecretInput('what is a private key?'), false);
  assert.equal(containsSecretInput('what is an xprv?'), false);
  assert.equal(containsSecretInput('Create a web wallet'), false);
  assert.equal(containsSecretInput(''), false);
});

test('classificationFailureCode maps the non-ETH reason to a fixed code', () => {
  assert.equal(
    classificationFailureCode(
      'non-ETH EVM chain requested: polygon; the evm-wallet profile covers ETH derivation only',
    ),
    'non-eth-evm-chain',
  );
  assert.equal(
    classificationFailureCode('cannot classify request'),
    'cannot classify request',
  );
});

test('valid request with the canary stops at the planner gate without persisting it', (t) => {
  const { result, reportPath } = runBuild(
    t,
    `Create a Web wallet ${CANARY}`,
    { BUILD_WALLET_STOP_AFTER_PLAN: '1' },
  );
  assert.equal(
    result.status,
    0,
    `stdout:\n${result.stdout}\nstderr:\n${result.stderr}`,
  );
  assert.ok(!result.stdout.includes(CANARY), 'stdout persisted the canary');
  assert.ok(!result.stderr.includes(CANARY), 'stderr persisted the canary');
  assert.equal(
    existsSync(reportPath),
    false,
    'the planner-gate stop hook writes no report',
  );
});
