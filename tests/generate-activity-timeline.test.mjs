// Guard for the activity-timeline generator's data-only-commit rule
// (fix-audit-2 Lane E, prebuild defect): a commit that touches nothing
// but the generated data file is not history, so it must not move the
// timeline or the provenance sha — otherwise the data file could never
// be fresh at its own tip and --check would always fail there.
// Run standalone: node --test tests/generate-activity-timeline.test.mjs
import { test } from 'node:test';
import assert from 'node:assert/strict';
import { spawnSync } from 'node:child_process';
import { chmodSync, mkdtempSync, rmSync, writeFileSync } from 'node:fs';
import { tmpdir } from 'node:os';
import { join } from 'node:path';
import { fileURLToPath } from 'node:url';
import { buildTimeline } from '../apps/web/scripts/generate-activity-timeline.mjs';

const repoRoot = fileURLToPath(new URL('../', import.meta.url));
const GENERATOR = join(
  repoRoot,
  'apps',
  'web',
  'scripts',
  'generate-activity-timeline.mjs',
);

const RS = String.fromCharCode(30);
const US = String.fromCharCode(31);
const NL = String.fromCharCode(10);
const TAB = String.fromCharCode(9);
const DATA_PATH = 'apps/web/src/wallet/activity-timeline-data.ts';

function commit(hash, date, subject, files) {
  return US + hash + US + date + US + subject + NL + files.join(NL);
}

const hashA = 'a'.repeat(40);
const hashB = 'b'.repeat(40);
const hashC = 'c'.repeat(40);

const commitA = commit(hashA, '2026-12-01', 'Fix something', [
  '10' + TAB + '2' + TAB + 'apps/web/src/wallet/vault.ts',
]);
const commitB = commit(hashB, '2026-12-02', 'Prebuild: regenerate activity-timeline data', [
  '32' + TAB + '7' + TAB + DATA_PATH,
]);
const commitC = commit(hashC, '2026-12-02', 'Add a widget', [
  '5' + TAB + '0' + TAB + 'apps/web/src/screens/x.tsx',
]);

test('a data-only regeneration commit does not move the timeline', () => {
  const base = buildTimeline(RS + commitB + RS + commitA, hashB);
  const withoutDataOnly = buildTimeline(RS + commitA, hashA);
  assert.equal(base.generatedFrom, hashA);
  assert.deepEqual(base, withoutDataOnly);
});

test('a real commit still moves the timeline', () => {
  const base = buildTimeline(RS + commitB + RS + commitA, hashB);
  const withReal = buildTimeline(RS + commitC + RS + commitB + RS + commitA, hashC);
  assert.equal(withReal.generatedFrom, hashC);
  assert.notDeepEqual(withReal, base);
});

// 1E-F22: --check verifies the file against git history. With git
// unavailable there is nothing to compare against, so a pass would be
// a vacuous pass — it must fail with a clear "cannot verify" message.
// The tests run the real generator with a failing `git` shim first in
// PATH; the generated file exists in this repo, so the old code's
// warn-and-keep path would have returned 0.
function runGeneratorWithFailingGit(args) {
  const bin = mkdtempSync(join(tmpdir(), 'bawa-f22-bin-'));
  try {
    const shim = join(bin, 'git');
    writeFileSync(shim, '#!/bin/sh\nexit 1\n', 'utf8');
    chmodSync(shim, 0o755);
    return spawnSync(process.execPath, [GENERATOR, ...args], {
      cwd: repoRoot,
      env: { ...process.env, PATH: bin + ':' + process.env.PATH },
      encoding: 'utf8',
    });
  } finally {
    rmSync(bin, { recursive: true, force: true });
  }
}

test('--check fails when git is unavailable', () => {
  const result = runGeneratorWithFailingGit(['--check']);
  assert.equal(result.status, 1, result.stdout + result.stderr);
  assert.match(result.stderr, /cannot verify/);
  assert.match(result.stderr, /git history unavailable/);
});

test('regenerate still keeps the existing file with a warning when git is unavailable', () => {
  // The source-tarball behaviour is unchanged: without --check the
  // generator keeps the existing file and exits 0.
  const result = runGeneratorWithFailingGit([]);
  assert.equal(result.status, 0, result.stdout + result.stderr);
  assert.match(result.stderr, /keeping the existing generated file/);
});
