// Regression tests for tools/hdwallet-gen/extended-key.js redact()
// (F-40). redact() must cover 64-hex private keys and WIF-shaped keys,
// not just extended keys and 100+ base58 runs. All fixtures are fake
// shape-only literals (repeated characters), never real keys.
import { describe, test } from 'node:test';
import assert from 'node:assert/strict';
import { createRequire } from 'node:module';

const require = createRequire(import.meta.url);
const { redact } = require('../tools/hdwallet-gen/extended-key.js');

describe('redact() (F-40)', () => {
  test('redacts a 64-hex private key', () => {
    const key = 'a'.repeat(64);
    assert.equal(redact(`key ${key} end`), 'key [REDACTED] end');
  });

  test('redacts a WIF private key', () => {
    const wif = `K${'1'.repeat(51)}`;
    assert.equal(redact(`key ${wif} end`), 'key [REDACTED] end');
  });

  test('still redacts an extended private key', () => {
    const xprv = `xprv${'1'.repeat(111)}`;
    assert.equal(redact(`key ${xprv} end`), 'key [REDACTED] end');
  });

  test('leaves ordinary text alone', () => {
    assert.equal(redact('nothing secret here'), 'nothing secret here');
  });
});
