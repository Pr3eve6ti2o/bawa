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

  test('assertValidMnemonic gate passes; no allowance remains', () => {
    const gated =
      'assertValidMnemonic(core, m);' +
      'const w = core.HDWallet.createWithMnemonic(m, ""); w.delete();';
    assert.deepEqual(
      analyseSource('apps/web/src/wallet/stonfi-signing.ts', gated),
      [],
    );
    const ungated =
      'const w = core.HDWallet.createWithMnemonic(m, ""); w.delete();';
    assert.equal(
      analyseSource('apps/web/src/wallet/stonfi-signing.ts', ungated)
        .length,
      1,
    );
    assert.equal(
      analyseSource('apps/web/src/wallet/send.ts', ungated).length,
      1,
    );
  });
});
