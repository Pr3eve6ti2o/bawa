// B49: the disposal/isValid lint catches new ungated sites.
import { describe, test } from 'node:test';
import assert from 'node:assert/strict';
import { analyseSource } from './check-wallet-core-disposal.mjs';

describe('check-wallet-core-disposal', () => {
  test('gated creation with disposal passes', () => {
    const source =
      'if (!core.Mnemonic.isValid(m)) throw new Error();' +
      'const w = core.HDWallet.createWithMnemonic(m, ""); w.delete();';
    assert.deepEqual(analyseSource('x.ts', source), []);
  });

  test('creation without disposal fails', () => {
    const source =
      'if (!core.Mnemonic.isValid(m)) throw new Error();' +
      'const w = core.HDWallet.createWithMnemonic(m, "");';
    assert.equal(analyseSource('x.ts', source).length, 1);
  });

  test('ungated mnemonic creation fails', () => {
    const source =
      'const w = core.HDWallet.createWithMnemonic(m, ""); w.delete();';
    assert.equal(analyseSource('x.ts', source).length, 1);
  });

  test('a known file growing another ungated site fails', () => {
    const one =
      'const w = core.HDWallet.createWithMnemonic(m, ""); w.delete();';
    assert.deepEqual(
      analyseSource('apps/web/src/wallet/stonfi-signing.ts', one),
      [],
    );
    assert.equal(
      analyseSource('apps/web/src/wallet/stonfi-signing.ts', one + one)
        .length,
      1,
    );
  });
});
