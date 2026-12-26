import { describe, test } from 'node:test';
import assert from 'node:assert/strict';
import { classifyProbe, probeTargets } from './probe-endpoints.mjs';

describe('probe-endpoints', () => {
  test('classifies live+CORS as ok and missing CORS as failure', () => {
    assert.deepEqual(
      classifyProbe({ status: 200, allowOrigin: '*', bodyClass: 'json-rpc-result' }),
      { live: true, cors: true, ok: true },
    );
    assert.equal(
      classifyProbe({ status: 200, allowOrigin: null, bodyClass: 'json-rpc-result' }).ok,
      false,
    );
    assert.equal(
      classifyProbe({ status: 0, allowOrigin: '*', bodyClass: 'unreachable' }).ok,
      false,
    );
  });

  test('targets carry the EVM flag and honour the chain filter', () => {
    const chains = [
      { id: 'ronin', evmChainId: 2020, rpcEndpoints: ['https://a.example'] },
      { id: 'starknet', evmChainId: null, rpcEndpoints: ['https://b.example'] },
    ];
    assert.deepEqual(probeTargets(chains, ['ronin']), [
      { chainId: 'ronin', evm: true, url: 'https://a.example' },
    ]);
    assert.equal(probeTargets(chains)[1].evm, false);
  });
});
