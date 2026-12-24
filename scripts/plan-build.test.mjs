// scripts/plan-build.test.mjs — tests for the PR2 planner (Lane B).
// Run: node scripts/plan-build.test.mjs
// Plain node:test; no dependencies.

import test from 'node:test';
import assert from 'node:assert/strict';
import { join, dirname } from 'node:path';
import { fileURLToPath } from 'node:url';
import { planFromRequest, planFromNaturalLanguage } from './plan-build.mjs';

const REGISTRY_DIR = join(
  dirname(fileURLToPath(import.meta.url)),
  '..',
  'registry',
);

function request(overrides = {}) {
  return {
    schemaVersion: 1,
    targets: ['web'],
    mode: 'opt-in-read-only',
    networks: [{ id: 'btc', profile: 'web-wallet' }],
    require: ['create', 'derive', 'receive'],
    broadcast: 'disabled',
    ...overrides,
  };
}

function codes(result) {
  assert.equal(result.ok, false, 'expected ok:false, got ok:true');
  return result.errors.map((e) => e.code);
}

test('Solana on web-wallet is rejected with CHAIN_NOT_SUPPORTED (solana aliases to sol; web-wallet does not list it)', () => {
  const result = planFromRequest(
    request({ networks: [{ id: 'solana', profile: 'web-wallet' }] }),
    REGISTRY_DIR,
  );
  assert.ok(
    codes(result).includes('CHAIN_NOT_SUPPORTED'),
    JSON.stringify(result.errors),
  );
  const error = result.errors.find(
    (e) => e.code === 'CHAIN_NOT_SUPPORTED',
  );
  assert.match(error.message, /sol/);
  assert.match(error.message, /web-wallet/);
  assert.match(error.message, /multichain-extended-wallet/);
});

test('Solana is rejected the same way through the natural-language entry point', () => {
  const result = planFromNaturalLanguage(
    'web-wallet',
    ['solana'],
    ['create', 'derive', 'receive'],
    'opt-in-read-only',
    'disabled',
    REGISTRY_DIR,
  );
  assert.ok(
    codes(result).includes('CHAIN_NOT_SUPPORTED'),
    JSON.stringify(result.errors),
  );
});

test('solana aliases to sol and plans on multichain-extended-wallet', () => {
  const result = planFromNaturalLanguage(
    'multichain-extended-wallet',
    ['solana'],
    ['create', 'derive', 'receive'],
    'opt-in-read-only',
    'disabled',
    REGISTRY_DIR,
  );
  assert.equal(result.ok, true, JSON.stringify(result.errors));
  assert.deepEqual(result.plan.chains, ['sol']);
});

test('polygon aliases to matic and plans on multichain-extended-wallet', () => {
  const result = planFromRequest(
    request({
      networks: [{ id: 'polygon', profile: 'multichain-extended-wallet' }],
    }),
    REGISTRY_DIR,
  );
  assert.equal(result.ok, true, JSON.stringify(result.errors));
  assert.deepEqual(result.plan.chains, ['matic']);
});

test('a registry chain no profile lists is CHAIN_NOT_SUPPORTED (cosmos)', () => {
  const result = planFromRequest(
    request({ networks: [{ id: 'cosmos', profile: 'web-wallet' }] }),
    REGISTRY_DIR,
  );
  assert.ok(
    codes(result).includes('CHAIN_NOT_SUPPORTED'),
    JSON.stringify(result.errors),
  );
  assert.ok(!codes(result).includes('UNKNOWN_CHAIN'));
});

test('unknown chain (monero) is rejected with UNKNOWN_CHAIN', () => {
  const result = planFromRequest(
    request({ networks: [{ id: 'monero', profile: 'web-wallet' }] }),
    REGISTRY_DIR,
  );
  assert.ok(
    codes(result).includes('UNKNOWN_CHAIN'),
    JSON.stringify(result.errors),
  );
  assert.ok(!codes(result).includes('CHAIN_NOT_SUPPORTED'));
});

test('valid request passes (web-wallet, btc, create+derive+receive)', () => {
  const result = planFromRequest(request(), REGISTRY_DIR);
  assert.equal(result.ok, true, JSON.stringify(result.errors));
  assert.deepEqual(result.plan.targets, ['web']);
  assert.equal(result.plan.profile, 'web-wallet');
  assert.deepEqual(result.plan.chains, ['btc']);
  assert.deepEqual(result.plan.operations, ['create', 'derive', 'receive']);
  assert.equal(result.plan.mode, 'opt-in-read-only');
  assert.equal(result.plan.engine.name, 'trust-wallet-core');
  assert.equal(result.plan.engine.version, '4.11.1'); // web/tools pin; Android AAR split is 4.8.4
});

test('valid request passes through the natural-language entry point', () => {
  // Registry v4: hd-wallet-cli supports create/derive/restore; receive is
  // DOCUMENTED_NOT_TESTED for a CLI (no receive UI), so it is not requested.
  const result = planFromNaturalLanguage(
    'hd-wallet-cli',
    ['btc'],
    ['create', 'derive'],
    'opt-in-read-only',
    'disabled',
    REGISTRY_DIR,
  );
  assert.equal(result.ok, true, JSON.stringify(result.errors));
  assert.deepEqual(result.plan.targets, ['cli']);
  assert.equal(result.plan.profile, 'hd-wallet-cli');
});

test('broadcast enabled is rejected with BROADCAST_NOT_DISABLED', () => {
  const result = planFromRequest(request({ broadcast: 'enabled' }), REGISTRY_DIR);
  assert.ok(
    codes(result).includes('BROADCAST_NOT_DISABLED'),
    JSON.stringify(result.errors),
  );
});

test('F-02 (Phase 4): broadcast enabled is allowed for an EVM web-wallet network', () => {
  const result = planFromRequest(
    request({
      broadcast: 'enabled',
      networks: [{ id: 'eth', profile: 'web-wallet' }],
    }),
    REGISTRY_DIR,
  );
  assert.equal(result.ok, true, JSON.stringify(result.errors));
});

test('F-02 (Phase 4): broadcast enabled is still rejected for the evm-wallet CLI profile', () => {
  const result = planFromRequest(
    request({
      broadcast: 'enabled',
      networks: [{ id: 'eth', profile: 'evm-wallet' }],
    }),
    REGISTRY_DIR,
  );
  assert.ok(
    codes(result).includes('BROADCAST_NOT_DISABLED'),
    JSON.stringify(result.errors),
  );
});

test('offline mode + balance is rejected with MODE_OPERATION_CONFLICT', () => {
  const result = planFromRequest(
    request({ mode: 'offline', require: ['create', 'balance'] }),
    REGISTRY_DIR,
  );
  assert.ok(
    codes(result).includes('MODE_OPERATION_CONFLICT'),
    JSON.stringify(result.errors),
  );
});

test('an operation the profile does not support is rejected (fee-quote: DOCUMENTED_NOT_TESTED for web-wallet, registry v4)', () => {
  const result = planFromRequest(
    request({ require: ['create', 'fee-quote'] }),
    REGISTRY_DIR,
  );
  assert.ok(
    codes(result).includes('OPERATION_NOT_SUPPORTED'),
    JSON.stringify(result.errors),
  );
  // opt-in-read-only mode: no mode conflict for fee-quote, only support.
  assert.ok(!codes(result).includes('MODE_OPERATION_CONFLICT'));
});

// A require list mixing supported and unsupported operations is
// rejected for the unsupported one: for web-wallet, local-sign and
// plan-transfer are IMPLEMENTED_AND_VERIFIED — only
// verify-signature is still DOCUMENTED_NOT_TESTED, so it is the
// operation this rejection comes from (this test was previously
// misnamed as a local-sign rejection).
test('a require list mixing supported and unsupported operations is rejected for the unsupported one (verify-signature: DOCUMENTED_NOT_TESTED for web-wallet, registry v4)', () => {
  const result = planFromRequest(
    request({
      require: ['create', 'plan-transfer', 'local-sign', 'verify-signature'],
    }),
    REGISTRY_DIR,
  );
  assert.ok(
    codes(result).includes('OPERATION_NOT_SUPPORTED'),
    JSON.stringify(result.errors),
  );
  // plan-transfer + verify-signature present, so no mode conflict.
  assert.ok(!codes(result).includes('MODE_OPERATION_CONFLICT'));
});

test('an operation the profile does not support is rejected (verify-signature: DOCUMENTED_NOT_TESTED for web-wallet, registry v4)', () => {
  const result = planFromRequest(
    request({ require: ['verify-signature'] }),
    REGISTRY_DIR,
  );
  assert.ok(
    codes(result).includes('OPERATION_NOT_SUPPORTED'),
    JSON.stringify(result.errors),
  );
});

test('unknown profile is rejected with UNKNOWN_PROFILE', () => {
  const result = planFromRequest(
    request({ networks: [{ id: 'btc', profile: 'no-such-wallet' }] }),
    REGISTRY_DIR,
  );
  assert.ok(
    codes(result).includes('UNKNOWN_PROFILE'),
    JSON.stringify(result.errors),
  );
});

test('known chain outside the profile is rejected (ton on watch-only-wallet)', () => {
  const result = planFromRequest(
    request({ networks: [{ id: 'ton', profile: 'watch-only-wallet' }] }),
    REGISTRY_DIR,
  );
  assert.ok(
    codes(result).includes('CHAIN_NOT_SUPPORTED'),
    JSON.stringify(result.errors),
  );
  const error = result.errors.find(
    (e) => e.code === 'CHAIN_NOT_SUPPORTED',
  );
  assert.match(error.message, /supported by:/);
});

test('local-sign without plan-transfer and verify-signature is a mode conflict', () => {
  const result = planFromRequest(
    request({ require: ['create', 'local-sign'] }),
    REGISTRY_DIR,
  );
  assert.ok(
    codes(result).includes('MODE_OPERATION_CONFLICT'),
    JSON.stringify(result.errors),
  );
});

test('invalid schema is rejected with INVALID_SCHEMA', () => {
  for (const bad of [
    request({ schemaVersion: 2 }),
    request({ targets: [] }),
    request({ targets: ['ios'] }),
    request({ mode: 'online' }),
    request({ networks: [] }),
    request({ require: [] }),
    request({ require: ['swap'] }),
  ]) {
    const result = planFromRequest(bad, REGISTRY_DIR);
    assert.ok(
      codes(result).includes('INVALID_SCHEMA'),
      JSON.stringify({ bad, errors: result.errors }),
    );
  }
  const missingBroadcast = request();
  delete missingBroadcast.broadcast;
  assert.ok(
    codes(planFromRequest(missingBroadcast, REGISTRY_DIR)).includes(
      'INVALID_SCHEMA',
    ),
  );
});

test('all errors are collected, not just the first', () => {
  const result = planFromRequest(
    request({
      broadcast: 'enabled',
      networks: [{ id: 'monero', profile: 'web-wallet' }],
    }),
    REGISTRY_DIR,
  );
  assert.ok(codes(result).includes('BROADCAST_NOT_DISABLED'));
  assert.ok(codes(result).includes('UNKNOWN_CHAIN'));
  assert.ok(result.errors.length >= 2);
});

test('TON derive passes under registry v4 (verified by the rebuilt app)', () => {
  // Registry v4 records TON derive as IMPLEMENTED_AND_VERIFIED (the rebuilt
  // app verified it), flipping the v1 fail-closed behaviour Lane B pinned.
  // TON fee-quote is still DOCUMENTED_NOT_TESTED and must fail closed.
  const derived = planFromRequest(
    request({
      networks: [{ id: 'ton', profile: 'web-wallet' }],
      require: ['derive'],
    }),
    REGISTRY_DIR,
  );
  assert.equal(derived.ok, true, JSON.stringify(derived.errors));
  const quoted = planFromRequest(
    request({
      networks: [{ id: 'ton', profile: 'web-wallet' }],
      require: ['create', 'fee-quote'],
    }),
    REGISTRY_DIR,
  );
  assert.ok(
    codes(quoted).includes('OPERATION_NOT_SUPPORTED'),
    JSON.stringify(quoted.errors),
  );
});

// Android merge (2026-12-24): apps/android is the full Bawa Android
// wallet (create/import/restore, vault, send, swap), replacing the
// watch-only starter whose create was NOT_SUPPORTED (B-3 decision,
// retired). The registry profile now records those operations as
// IMPLEMENTED_AND_VERIFIED, so the planner must accept Android create
// and the other core operations for a core chain. Per-chain vetoes
// still apply: fee-quote for TON stays DOCUMENTED_NOT_TESTED in
// chainSupport and must fail closed.
test('android-wallet core operations pass under the merged profile', () => {
  for (const operation of [
    'create', 'derive', 'restore', 'receive', 'balance', 'history',
    'fee-quote', 'plan-transfer',
    // local-sign is excluded: the planner requires plan-transfer +
    // verify-signature companions, and verify-signature stays
    // DOCUMENTED_NOT_TESTED, so a local-sign plan fails closed by design.
  ]) {
    const result = planFromRequest(
      request({
        networks: [{ id: 'btc', profile: 'android-wallet' }],
        require: [operation],
      }),
      REGISTRY_DIR,
    );
    assert.equal(result.ok, true, JSON.stringify({ operation, errors: result.errors }));
  }
});

test('android-wallet create passes the natural-language planner (merged app creates on-device)', () => {
  const result = planFromNaturalLanguage(
    'android-wallet',
    ['btc', 'eth', 'trx', 'ton'],
    ['create'],
    'opt-in-read-only',
    'disabled',
    REGISTRY_DIR,
  );
  assert.equal(result.ok, true, JSON.stringify(result.errors));
});

test('android-wallet fee-quote for TON still fails closed (chainSupport veto)', () => {
  const result = planFromRequest(
    request({
      networks: [{ id: 'ton', profile: 'android-wallet' }],
      require: ['fee-quote'],
    }),
    REGISTRY_DIR,
  );
  assert.equal(result.ok, false, JSON.stringify(result));
  assert.ok(
    codes(result).includes('OPERATION_NOT_SUPPORTED'),
    JSON.stringify(result.errors),
  );
});

// L7 L5, updated for the current registry: web-power-user lists all
// 95 chains and records history as PARTIAL (validator rule C-M44:
// some chains lack verified history), so a history plan under it
// fails closed at the profile level for every chain, eth included.
// The chainSupport veto itself is pinned by the android-wallet
// TON fee-quote test above.
test('history under web-power-user fails closed (profile PARTIAL over 95 chains)', () => {
  for (const chain of ['bsc', 'base', 'eth']) {
    const result = planFromRequest(
      request({
        networks: [{ id: chain, profile: 'web-power-user' }],
        require: ['history'],
      }),
      REGISTRY_DIR,
    );
    assert.equal(result.ok, false, JSON.stringify({ chain, result }));
    assert.ok(
      codes(result).includes('OPERATION_NOT_SUPPORTED'),
      JSON.stringify(result.errors),
    );
    assert.match(
      result.errors.find((e) => e.code === 'OPERATION_NOT_SUPPORTED').message,
      /PARTIAL/,
    );
  }
});
