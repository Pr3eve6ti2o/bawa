// Unit tests for scripts/gate-verdict.mjs (F-41).
import { describe, test } from 'node:test';
import assert from 'node:assert/strict';
import { verdict } from '../scripts/gate-verdict.mjs';

describe('verdict()', () => {
  test('no failures and no skips is a plain OK', () => {
    assert.equal(verdict(0, []), 'quality-gates: OK');
  });

  test('skips are named and the run is still OK', () => {
    assert.equal(
      verdict(0, ['android-tests']),
      'quality-gates: OK with skips (1 skipped: android-tests)',
    );
    // Phase 4, F-41: a non-intentional skip is missing evidence, not OK.
    assert.equal(
      verdict(0, ['android-tests', 'web-build']),
      'quality-gates: INCOMPLETE (1 missing evidence: web-build) (1 skipped: android-tests)',
    );
  });

  test('evidence-missing skips are INCOMPLETE, naming the missing evidence', () => {
    assert.equal(
      verdict(0, ['audit-pip', 'sast-bandit', 'sast-ruff']),
      'quality-gates: INCOMPLETE (3 missing evidence: audit-pip, sast-bandit, sast-ruff)',
    );
    assert.equal(
      verdict(0, ['audit-npm-engine']),
      'quality-gates: INCOMPLETE (1 missing evidence: audit-npm-engine)',
    );
  });

  test('failures are FAILED, and skips are listed too', () => {
    assert.equal(
      verdict(2, []),
      'quality-gates: FAILED (2 gates failed)',
    );
    assert.equal(
      verdict(1, ['android-tests']),
      'quality-gates: FAILED (1 gates failed) (1 skipped: android-tests)',
    );
  });
});
