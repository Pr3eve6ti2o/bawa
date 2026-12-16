import test from 'node:test';
import assert from 'node:assert/strict';
import fs from 'node:fs';
import os from 'node:os';
import path from 'node:path';
import { fileURLToPath } from 'node:url';

import {
  validateAll,
  validateCapabilityDrift,
} from '../scripts/validate-registry.mjs';

const repoRoot = fileURLToPath(new URL('../', import.meta.url));
const registryDir = path.join(repoRoot, 'registry');

const statuses = new Set([
  'IMPLEMENTED_AND_VERIFIED',
  'DOCUMENTED_NOT_TESTED',
  'PROPOSED',
  'OPEN',
  'UNVERIFIED',
  'EXTERNALLY_DEPENDENT',
]);

const operations = [
  'generate',
  'derive',
  'watch-only',
  'receive-address',
  'import',
  'recover',
  'send',
  'sign',
  'broadcast',
  'confirm',
];

const profileFields = [
  'id',
  'platform',
  'chains',
  'engine',
  'ui',
  'security',
  'verification',
  'status',
  'sources',
  'operations',
];

function readJson(filename) {
  return JSON.parse(fs.readFileSync(filename, 'utf8'));
}

function readRegistry(dir, name) {
  const filename = path.join(dir, `${name}.json`);
  const document = readJson(filename);
  const entries = Array.isArray(document)
    ? document
    : (document?.entries ?? document?.[name]);

  assert.ok(Array.isArray(entries), `${name}.json must contain an entries array`);
  assert.ok(entries.length > 0, `${name}.json must not be empty`);

  return { filename, document, entries };
}

function makeFixture(t) {
  const dir = fs.mkdtempSync(path.join(os.tmpdir(), 'bawa-registry-'));
  t.after(() => fs.rmSync(dir, { recursive: true, force: true }));

  // Include the schemas and dereference links to keep all mutations isolated.
  fs.cpSync(registryDir, dir, { recursive: true, dereference: true });
  return dir;
}

function mutateRegistry(dir, name, mutate) {
  const { filename, document, entries } = readRegistry(dir, name);
  const result = mutate(entries);
  fs.writeFileSync(filename, `${JSON.stringify(document, null, 2)}\n`, 'utf8');
  return result;
}

function assertErrorMentions(errors, id) {
  assert.equal(typeof id, 'string');
  assert.ok(
    errors.some((error) => error.includes(id)),
    `Expected an error mentioning "${id}"; received:\n${errors.join('\n') || '(none)'}`,
  );
}

test('the real registry validates with the expected counts', async () => {
  const { errors, counts } = await validateAll(registryDir);

  assert.deepEqual(errors, []);
  // 10 files: four schemas + six registry files (profiles,
  // capabilities, engines, ui, chains, tokens). The validator now loads the
  // chains/tokens schemas too (C-L12); the old count of 7 predates tokens.json.
  assert.equal(counts.files, 10);
  // 157 = profiles 12 + capabilities 9 + engines 6 + ui 12 +
  // chains 95 + tokens 23: validateAll counts every collection, not
  // profiles alone. Capabilities went 8 -> 9 with the C-M43 op-mainnet entry;
  // ui went 11 -> 12 with the style-b-polished-financial entry on the
  // fix-audit-3 HEAD side (lanes A/D/F). Tokens went 22 -> 23 with the
  // Starknet ETH entry (DexScreener price fallback) on the registry-regen
  // lane. Chains went 87 -> 95 in the chain-expansion programme; this
  // pin was not moved with it and failed in CI (run 48851317367).
  // Engines went 157 -> 158 with the wallet-core 4.10.0 adoption
  // (enable-all Batch 2, DECISIONS section 118). Verified first-hand:
  // node scripts/validate-registry.mjs reports 158 entries.
  assert.equal(counts.entries, 158);
});

test('a profile missing its required status is rejected', async (t) => {
  const dir = makeFixture(t);
  const id = mutateRegistry(dir, 'profiles', (profiles) => {
    const profile = profiles[0];
    assert.ok(Object.hasOwn(profile, 'status'));
    delete profile.status;
    return profile.id;
  });

  const { errors } = await validateAll(dir);
  assertErrorMentions(errors, id);
});

test('a UI entry with a status outside the enum is rejected', async (t) => {
  const dir = makeFixture(t);
  const id = mutateRegistry(dir, 'ui', (entries) => {
    entries[0].status = 'VERIFIED';
    return entries[0].id;
  });

  const { errors } = await validateAll(dir);
  assertErrorMentions(errors, id);
});

test('an unknown profile id is rejected', async (t) => {
  const dir = makeFixture(t);
  mutateRegistry(dir, 'profiles', (profiles) => {
    profiles[0].id = 'super-wallet';
  });

  const { errors } = await validateAll(dir);
  assert.ok(errors.length > 0, 'Expected an unknown profile id to be rejected');
});

test('an unknown UI foundation reference is rejected', async (t) => {
  const dir = makeFixture(t);
  mutateRegistry(dir, 'profiles', (profiles) => {
    const profile = profiles.find((entry) => entry.id === 'web-wallet');
    assert.ok(profile, 'Expected the web-wallet profile');
    profile.ui.foundation = 'no-such-template';
  });

  const { errors } = await validateAll(dir);
  assert.ok(
    errors.length > 0,
    'Expected an unknown UI foundation reference to be rejected',
  );
});

test('a duplicate engine id is rejected', async (t) => {
  const dir = makeFixture(t);
  mutateRegistry(dir, 'engines', (entries) => {
    entries.push({ ...entries[0] });
  });

  const { errors } = await validateAll(dir);
  assert.ok(errors.length > 0, 'Expected a duplicate engine id to be rejected');
});

test('C-M43: send marked IMPLEMENTED_AND_VERIFIED is permitted once demonstrated', async (t) => {
  // The old hard rule forbade I&V for send outright. It is gone:
  // the live OP Mainnet send of 2026-11-29 demonstrated send, so
  // the registry must be able to record it.
  const dir = makeFixture(t);
  mutateRegistry(dir, 'capabilities', (entries) => {
    assert.ok(Object.hasOwn(entries[0].capabilities, 'send'));
    entries[0].capabilities.send = 'IMPLEMENTED_AND_VERIFIED';
  });

  const { errors } = await validateAll(dir);
  assert.ok(
    !errors.some((error) =>
      /hard[\s-]*rule/i.test(error)
      || (/\bsend\b/i.test(error) && error.includes('IMPLEMENTED_AND_VERIFIED')),
    ),
    `Expected no send hard-rule error; received:\n${errors.join('\n') || '(none)'}`,
  );
});

test('T44-F9: a profile platform outside the enum is rejected', async (t) => {
  const dir = makeFixture(t);
  mutateRegistry(dir, 'profiles', (profiles) => {
    profiles[0].platform = 'ios';
  });

  const { errors } = await validateAll(dir);
  assert.ok(errors.length > 0, 'Expected an unknown platform to be rejected');
  assertErrorMentions(errors, 'platform');
});

test('C-M43: a profile claiming send as implemented is permitted once demonstrated', async (t) => {
  // The old T44-F9 hard rule forbade `send` in a profile's
  // implemented list outright. It is gone with the entries hard
  // rule: the live OP Mainnet send demonstrated it, and
  // build-wallet.mjs reports the list verbatim, so a profile may
  // now claim it — in prose with evidence, as web-wallet does.
  const dir = makeFixture(t);
  mutateRegistry(dir, 'profiles', (profiles) => {
    profiles[0].implemented = [...(profiles[0].implemented ?? []), 'send'];
  });

  const { errors } = await validateAll(dir);
  assert.ok(
    !errors.some((error) =>
      /hard[\s-]*rule/i.test(error) && /\bsend\b/i.test(error),
    ),
    `Expected no send hard-rule error; received:\n${errors.join('\n') || '(none)'}`,
  );
});

test('C-M44: the template profiles claim history PARTIAL, not IMPLEMENTED_AND_VERIFIED', () => {
  const profiles = readJson(path.join(registryDir, 'profiles.json'));
  for (const id of ['web-multichain-portfolio', 'web-merchant-receive', 'web-power-user']) {
    const profile = profiles.find((entry) => entry.id === id);
    assert.ok(profile, `Expected a ${id} profile`);
    assert.equal(
      profile.operations.history,
      'PARTIAL',
      `${id}.operations.history must be PARTIAL — bsc, base, opbnb, metis and fantom are balance-only`,
    );
  }
  // Control: multichain-extended-wallet is still PARTIAL (all 9 of its
  // chains are now history-verified after the registry-regen bsc/base
  // flips; re-rating the claim is a separate decision).
  const extended = profiles.find((entry) => entry.id === 'multichain-extended-wallet');
  assert.equal(extended.operations.history, 'PARTIAL');
});

test('C-M44: a profile claiming history IMPLEMENTED_AND_VERIFIED without full coverage is rejected', async (t) => {
  const fixture = makeRepoFixture(t);
  // Fixture profile: web-multichain-portfolio lists the still-blocked
  // opbnb/metis/fantom chains. (multichain-extended-wallet was the fixture
  // until the registry-regen lane verified bsc/base, leaving all 9 of its
  // chains verified and the minimum rule with nothing to reject.)
  mutateFixtureProfile(fixture, 'web-multichain-portfolio', (profile) => {
    profile.operations.history = 'IMPLEMENTED_AND_VERIFIED';
  });
  const { errors } = await validateAll(fixture.registry, undefined, fixture.root);
  assert.ok(
    errors.some((error) =>
      error.includes('web-multichain-portfolio') && error.includes('PARTIAL'),
    ),
    `Expected a history minimum-rule error; received:\n${errors.join('\n') || '(none)'}`,
  );
  assert.ok(
    errors.some((error) => error.includes('opbnb') && error.includes('metis')),
    `Expected the error to name the lacking chains; received:\n${errors.join('\n') || '(none)'}`,
  );
});

test('C-M43: the op-mainnet entry records the live send as IMPLEMENTED_AND_VERIFIED', () => {
  const { entries } = readRegistry(registryDir, 'capabilities');
  const op = entries.find((entry) => entry.id === 'op-mainnet');
  assert.ok(op, 'Expected an op-mainnet capability entry');
  for (const operation of ['send', 'sign', 'broadcast']) {
    assert.equal(
      op.capabilities[operation],
      'IMPLEMENTED_AND_VERIFIED',
      `op-mainnet.${operation} must be IMPLEMENTED_AND_VERIFIED`,
    );
  }
  assert.ok(
    op.notes.includes('0x51fb1b71026f6e562698839a7822ec92fd14999afa86f57460fb548afa682a05'),
    'op-mainnet notes must cite the live-send transaction hash',
  );
  assert.ok(
    op.notes.includes('160,185,250'),
    'op-mainnet notes must cite the live-send block',
  );
  // eth-mainnet is IMPLEMENTED_AND_VERIFIED in the merged registry
  // (fix-audit-3 Lane F, 1H-F69, at main 4f9b33d9: the live EVM Send
  // of 2026-11-29 covers the eth entries as well as op-mainnet).
  // The pre-merge C-M43 text asserting DOCUMENTED_NOT_TESTED here
  // predates that Lane F change.
  const eth = entries.find((entry) => entry.id === 'eth-mainnet');
  assert.ok(eth, 'Expected an eth-mainnet capability entry');
  for (const operation of ['send', 'sign', 'broadcast']) {
    assert.equal(
      eth.capabilities[operation],
      'IMPLEMENTED_AND_VERIFIED',
      `eth-mainnet.${operation} must be IMPLEMENTED_AND_VERIFIED`,
    );
  }
});

test('T44-F9: a profile implemented list that is not an array of strings is rejected', async (t) => {
  const dir = makeFixture(t);
  mutateRegistry(dir, 'profiles', (profiles) => {
    profiles[0].missing = 'send';
  });

  const { errors } = await validateAll(dir);
  assert.ok(errors.length > 0, 'Expected a non-array missing list to be rejected');
  assertErrorMentions(errors, 'missing');
});

test('T44-F9: a profile with empty chains is rejected', async (t) => {
  const dir = makeFixture(t);
  mutateRegistry(dir, 'profiles', (profiles) => {
    profiles[0].chains = [];
  });

  const { errors } = await validateAll(dir);
  assert.ok(errors.length > 0, 'Expected empty chains to be rejected');
  assertErrorMentions(errors, 'chains');
});

test('L-4: a profile listing an expansion chain validates (chain vocabulary is chains.json, not the old 13)', async (t) => {
  const dir = makeFixture(t);
  mutateRegistry(dir, 'profiles', (profiles) => {
    profiles[0].chains = [...profiles[0].chains, 'gnosis'];
  });
  // chainSupport must stay in lockstep with the profiles listing the
  // chain (validateOperationsV2): gnosis is listed by the three Phase 8
  // template profiles (portfolio, merchant, power-user), so the roll-up
  // is updated to those three plus the profile now listing it.
  const capabilitiesPath = path.join(dir, 'capabilities.json');
  const capabilities = JSON.parse(fs.readFileSync(capabilitiesPath, 'utf8'));
  capabilities.chainSupport.gnosis.profiles = [
    'hd-wallet-cli',
    'web-multichain-portfolio',
    'web-merchant-receive',
    'web-power-user',
  ];
  fs.writeFileSync(capabilitiesPath, `${JSON.stringify(capabilities, null, 2)}\n`, 'utf8');

  const { errors } = await validateAll(dir);
  assert.deepEqual(errors, [], `gnosis must validate: ${errors.join('\n')}`);
});

test('L-4: a profile listing an unknown chain is still rejected', async (t) => {
  const dir = makeFixture(t);
  mutateRegistry(dir, 'profiles', (profiles) => {
    profiles[0].chains = [...profiles[0].chains, 'no-such-chain'];
  });

  const { errors } = await validateAll(dir);
  assert.ok(errors.length > 0, 'Expected an unknown chain to be rejected');
  assertErrorMentions(errors, 'no-such-chain');
});

test('every profile contains all required profile schema fields', () => {
  const { entries: profiles } = readRegistry(registryDir, 'profiles');
  assert.equal(profiles.length, 12);

  for (const profile of profiles) {
    for (const field of profileFields) {
      assert.ok(
        Object.hasOwn(profile, field),
        `${profile.id ?? '<unnamed profile>'} is missing "${field}"`,
      );
      assert.notEqual(
        profile[field],
        undefined,
        `${profile.id ?? '<unnamed profile>'}.${field} must not be undefined`,
      );
    }
  }
});

test('all nine capability entries have explicit statuses for all ten operations', () => {
  const { entries } = readRegistry(registryDir, 'capabilities');
  assert.equal(entries.length, 9);

  for (const entry of entries) {
    const capabilities = entry.capabilities;
    assert.ok(
      capabilities !== null
        && typeof capabilities === 'object'
        && !Array.isArray(capabilities),
      `${entry.id} must have a capabilities object`,
    );

    for (const operation of operations) {
      const label = `${entry.id}.capabilities.${operation}`;

      assert.ok(
        Object.hasOwn(capabilities, operation),
        `${label} must be present`,
      );
      assert.notEqual(
        capabilities[operation],
        undefined,
        `${label} must not be undefined`,
      );
      assert.ok(
        statuses.has(capabilities[operation]),
        `${label} must have a recognised status, got ${JSON.stringify(capabilities[operation])}`,
      );
    }
  }
});

test('schema files are valid JSON and declare draft 2020-12', () => {
  for (const filename of ['profile.schema.json', 'registry.schema.json']) {
    const schema = readJson(path.join(registryDir, 'schemas', filename));

    assert.equal(
      typeof schema.$schema,
      'string',
      `${filename} must declare $schema`,
    );
    assert.match(
      schema.$schema,
      /2020-12/,
      `${filename} must declare JSON Schema draft 2020-12`,
    );
  }
});

// T46: registry-claims, engine-pin and profile-asset checks. The
// fixture is a minimal repo scaffold (registry + tool pin + ai files)
// so validateAll can run with an explicit repo root.
const PROFILE_IDS = [
  'hd-wallet-cli',
  'bitcoin-wallet',
  'evm-wallet',
  'multichain-wallet',
  'web-wallet',
  'android-wallet',
  'watch-only-wallet',
  'multichain-extended-wallet',
  'web-minimal-starter',
  'web-multichain-portfolio',
  'web-merchant-receive',
  'web-power-user',
];

function promptFile(id) {
  return id === 'hd-wallet-cli' ? 'create-hd-wallet.md' : `create-${id}.md`;
}

function makeRepoFixture(t, { pin = '4.11.1', webPin = '4.11.1' } = {}) {
  const root = fs.mkdtempSync(path.join(os.tmpdir(), 'bawa-t46-repo-'));
  t.after(() => fs.rmSync(root, { recursive: true, force: true }));
  const registry = path.join(root, 'registry');
  fs.cpSync(registryDir, registry, { recursive: true, dereference: true });
  const toolDir = path.join(root, 'tools', 'hdwallet-gen');
  fs.mkdirSync(toolDir, { recursive: true });
  fs.writeFileSync(
    path.join(toolDir, 'package.json'),
    `${JSON.stringify({ name: '@bawa/hdwallet-gen', dependencies: { '@trustwallet/wallet-core': pin } }, null, 2)}\n`,
    'utf8',
  );
  const webDir = path.join(root, 'apps', 'web');
  fs.mkdirSync(webDir, { recursive: true });
  fs.writeFileSync(
    path.join(webDir, 'package.json'),
    `${JSON.stringify({ name: '@bawa/web', dependencies: { '@trustwallet/wallet-core': webPin } }, null, 2)}\n`,
    'utf8',
  );
  for (const id of PROFILE_IDS) {
    fs.mkdirSync(path.join(root, 'ai', 'profiles'), { recursive: true });
    fs.mkdirSync(path.join(root, 'ai', 'prompts'), { recursive: true });
    fs.writeFileSync(path.join(root, 'ai', 'profiles', `${id}.md`), `# ${id}\n`, 'utf8');
    fs.writeFileSync(path.join(root, 'ai', 'prompts', promptFile(id)), `# ${id}\n`, 'utf8');
  }
  return { root, registry };
}

function mutateFixtureProfile(fixture, id, mutate) {
  const filename = path.join(fixture.registry, 'profiles.json');
  const profiles = readJson(filename);
  const profile = profiles.find((entry) => entry.id === id);
  assert.ok(profile, `Expected a ${id} profile`);
  mutate(profile);
  fs.writeFileSync(filename, `${JSON.stringify(profiles, null, 2)}\n`, 'utf8');
}

test('C-M43: an implemented send claim is allowed for the evidenced web-wallet profile', async (t) => {
  // The old T46 hard rule rejected a bare `send` claim outright.
  // It is gone with the entries hard rule (C-M43): the live OP
  // Mainnet send demonstrated it. The evidence gate survives via
  // the wording rule — web-wallet's operations map verifies
  // plan-transfer and local-sign, so its send claim is allowed.
  const fixture = makeRepoFixture(t);
  mutateFixtureProfile(fixture, 'web-wallet', (profile) => {
    profile.implemented = ['send'];
  });
  const { errors } = await validateAll(fixture.registry, undefined, fixture.root);
  assert.ok(
    !errors.some((error) => /\bsend\b/i.test(error)),
    `Expected no send-claim error; received:\n${errors.join('\n') || '(none)'}`,
  );
  // The same bare claim on an unverified profile is still rejected
  // by the wording rule.
  mutateFixtureProfile(fixture, 'hd-wallet-cli', (profile) => {
    profile.implemented = ['send'];
  });
  const { errors: errors2 } = await validateAll(fixture.registry, undefined, fixture.root);
  assert.ok(
    errors2.some((error) => /\bsend\b/i.test(error)),
    `Expected a send-claim error for hd-wallet-cli; received:\n${errors2.join('\n') || '(none)'}`,
  );
});

test('T46: send/sign/broadcast wording variants are rejected for an unverified profile', async (t) => {
  const fixture = makeRepoFixture(t);
  mutateFixtureProfile(fixture, 'hd-wallet-cli', (profile) => {
    profile.implemented = [
      'Sending BTC to friends',
      'SIGNING support',
      'broadcasting transactions',
    ];
  });
  const { errors } = await validateAll(fixture.registry, undefined, fixture.root);
  for (const wording of ['Sending BTC', 'SIGNING', 'broadcasting']) {
    assert.ok(
      errors.some((error) => error.includes(wording)),
      `Expected an error mentioning "${wording}"; received:\n${errors.join('\n') || '(none)'}`,
    );
  }
});

test('T46 re-audit: euphemistic capability claims are rejected for an unverified profile', async (t) => {
  const fixture = makeRepoFixture(t);
  mutateFixtureProfile(fixture, 'hd-wallet-cli', (profile) => {
    profile.implemented = [
      'sent transactions',
      'signature creation',
      'submit transactions',
    ];
  });
  const { errors } = await validateAll(fixture.registry, undefined, fixture.root);
  for (const wording of ['sent transactions', 'signature creation', 'submit transactions']) {
    assert.ok(
      errors.some((error) => error.includes(wording)),
      `Expected an error mentioning "${wording}"; received:\n${errors.join('\n') || '(none)'}`,
    );
  }
});

// Registry v2 (PR2 Lane A, 2026-11-19): the web wallet's send/sign claims
// are allowed because its operations map verifies plan-transfer and
// local-sign (IMPLEMENTATION-REPORT.md section 6 item 6). Broadcast
// wording is allowed only when scoped to EVM chains in the web-wallet
// profile (Phase 4, F-02: live EVM Send since 2026-11-29); a bare
// broadcast claim is still rejected.
test('Registry v2: an evidenced web-wallet send/sign claim is allowed, unscoped broadcast is not', async (t) => {
  const fixture = makeRepoFixture(t);
  mutateFixtureProfile(fixture, 'web-wallet', (profile) => {
    profile.implemented = [
      'Sending BTC to friends',
      'offline SIGNING via AnySigner',
    ];
  });
  const { errors } = await validateAll(fixture.registry, undefined, fixture.root);
  assert.ok(
    !errors.some((error) => /Sending BTC/i.test(error) || /SIGNING/i.test(error)),
    `Expected no send/sign error for the evidenced web-wallet claim; received:\n${errors.join('\n') || '(none)'}`,
  );
  mutateFixtureProfile(fixture, 'web-wallet', (profile) => {
    profile.implemented = [...profile.implemented, 'broadcasting transactions'];
  });
  const { errors: errors2 } = await validateAll(fixture.registry, undefined, fixture.root);
  assert.ok(
    errors2.some((error) => error.includes('broadcasting transactions')),
    `Expected a broadcast-claim error; received:\n${errors2.join('\n') || '(none)'}`,
  );
  // Phase 4, F-02: an EVM-scoped broadcast claim in the web-wallet
  // profile is true and allowed.
  mutateFixtureProfile(fixture, 'web-wallet', (profile) => {
    profile.implemented = [
      ...profile.implemented,
      'Mainnet broadcast for EVM chains (live Send since 2026-11-29)',
    ];
  });
  const { errors: errors3 } = await validateAll(fixture.registry, undefined, fixture.root);
  assert.ok(
    !errors3.some((error) =>
      error.includes('Mainnet broadcast for EVM chains'),
    ),
    `Expected no error for the EVM-scoped broadcast claim; received:\n${errors3.join('\n') || '(none)'}`,
  );
});

// Phase 4, F-04: an implemented[] entry must not say the feature is
// not implemented, and an operation the operations map marks
// NOT_SUPPORTED must not be claimed live in implemented[]. A
// partially-live operation is PARTIAL, not NOT_SUPPORTED.
test('F-04 (Phase 4): negative-implementation phrasing in implemented[] is rejected', async (t) => {
  const fixture = makeRepoFixture(t);
  mutateFixtureProfile(fixture, 'web-wallet', (profile) => {
    profile.implemented = [
      'auto-lock is not yet implemented',
      'no lock screen exists',
      'prices are not supported',
      'this feature does not exist',
    ];
  });
  const { errors } = await validateAll(fixture.registry, undefined, fixture.root);
  for (const wording of ['not yet implemented', 'no lock screen exists', 'not supported', 'does not exist']) {
    assert.ok(
      errors.some((error) => error.includes(wording)),
      `Expected an error mentioning "${wording}"; received:\n${errors.join('\n') || '(none)'}`,
    );
  }
});

test('F-04 (Phase 4): a NOT_SUPPORTED operation claimed live in implemented[] is rejected', async (t) => {
  const fixture = makeRepoFixture(t);
  mutateFixtureProfile(fixture, 'multichain-extended-wallet', (profile) => {
    profile.operations.history = 'NOT_SUPPORTED';
    profile.implemented = ['live transaction history for eight chains'];
  });
  const { errors } = await validateAll(fixture.registry, undefined, fixture.root);
  assert.ok(
    errors.some((error) => /history/i.test(error) && /NOT_SUPPORTED/i.test(error)),
    `Expected a history/NOT_SUPPORTED error; received:\n${errors.join('\n') || '(none)'}`,
  );
});

test('F-04 (Phase 4): PARTIAL is a recognised status and a partial history claim is allowed', async (t) => {
  const fixture = makeRepoFixture(t);
  mutateFixtureProfile(fixture, 'multichain-extended-wallet', (profile) => {
    profile.operations.history = 'PARTIAL';
    profile.implemented = ['live transaction history for 26 chains'];
  });
  const { errors } = await validateAll(fixture.registry, undefined, fixture.root);
  assert.ok(
    !errors.some((error) => /history/i.test(error)),
    `Expected no history error for the PARTIAL claim; received:\n${errors.join('\n') || '(none)'}`,
  );
});

// Phase 4, F-17: the coins table is validated — shape per entry plus
// the cross-reference to chainSupport (a coin's bawaChainId, when set,
// must name a real chain; registryId must equal the coin's key).
function mutateFixtureCapabilities(fixture, mutate) {
  const filename = path.join(fixture.registry, 'capabilities.json');
  const capabilities = readJson(filename);
  mutate(capabilities);
  fs.writeFileSync(filename, `${JSON.stringify(capabilities, null, 2)}\n`, 'utf8');
}

test('F-17 (Phase 4): a coin whose bawaChainId names no chain is rejected', async (t) => {
  const fixture = makeRepoFixture(t);
  mutateFixtureCapabilities(fixture, (capabilities) => {
    capabilities.coins.bitcoin.bawaChainId = 'no-such-chain';
  });
  const { errors } = await validateAll(fixture.registry, undefined, fixture.root);
  assert.ok(
    errors.some((error) => /bawaChainId/i.test(error) && /no-such-chain/.test(error)),
    `Expected a bawaChainId error; received:\n${errors.join('\n') || '(none)'}`,
  );
});

test('F-17 (Phase 4): a coin whose registryId differs from its key is rejected', async (t) => {
  const fixture = makeRepoFixture(t);
  mutateFixtureCapabilities(fixture, (capabilities) => {
    capabilities.coins.bitcoin.registryId = 'bitcon';
  });
  const { errors } = await validateAll(fixture.registry, undefined, fixture.root);
  assert.ok(
    errors.some((error) => /registryId/i.test(error)),
    `Expected a registryId error; received:\n${errors.join('\n') || '(none)'}`,
  );
});

test('F-17 (Phase 4): a coin missing a required field is rejected', async (t) => {
  const fixture = makeRepoFixture(t);
  mutateFixtureCapabilities(fixture, (capabilities) => {
    delete capabilities.coins.bitcoin.decimals;
  });
  const { errors } = await validateAll(fixture.registry, undefined, fixture.root);
  assert.ok(
    errors.some((error) => /decimals/i.test(error)),
    `Expected a decimals error; received:\n${errors.join('\n') || '(none)'}`,
  );
});

// Registry v4 shape: version 4, per-profile operations, chainSupport.
const V2_OPERATIONS = [
  'create',
  'derive',
  'restore',
  'receive',
  'balance',
  'history',
  'fee-quote',
  'plan-transfer',
  'local-sign',
  'verify-signature',
];
const V2_STATUSES = new Set([
  'IMPLEMENTED_AND_VERIFIED',
  'STARTER_IMPLEMENTED_AND_VERIFIED',
  'DOCUMENTED_NOT_TESTED',
  'NOT_SUPPORTED',
  'PARTIAL',
]);

test('Registry v4: version is 4, every profile has all ten operations, chainSupport covers every chain', () => {
  const { entries: profiles } = readRegistry(registryDir, 'profiles');
  const capabilities = readJson(path.join(registryDir, 'capabilities.json'));
  assert.equal(capabilities.version, 4);
  const chainSupport = capabilities.chainSupport;
  assert.ok(chainSupport !== null && typeof chainSupport === 'object');

  const chainToProfiles = new Map();
  for (const profile of profiles) {
    const operations = profile.operations;
    assert.ok(
      operations !== null && typeof operations === 'object' && !Array.isArray(operations),
      `${profile.id} must have an operations object`,
    );
    for (const operation of V2_OPERATIONS) {
      assert.ok(
        Object.hasOwn(operations, operation),
        `${profile.id}.operations.${operation} must be present`,
      );
      assert.ok(
        V2_STATUSES.has(operations[operation]),
        `${profile.id}.operations.${operation} must have a recognised v2 status, got ${JSON.stringify(operations[operation])}`,
      );
    }
    assert.equal(
      Object.keys(operations).length,
      10,
      `${profile.id}.operations must contain exactly the 10 wallet-build operations`,
    );
    for (const chain of profile.chains) {
      if (!chainToProfiles.has(chain)) chainToProfiles.set(chain, []);
      chainToProfiles.get(chain).push(profile.id);
    }
  }
  // Registry v4: chainSupport covers the full 87-chain vocabulary from the
  // registry schema, not just the 13 chains profiles list.
  const registrySchema = readJson(
    path.join(registryDir, 'schemas', 'registry.schema.json'),
  );
  const chainSupportChains =
    registrySchema.properties.chainSupport.propertyNames.enum;
  assert.deepEqual(
    Object.keys(chainSupport).sort(),
    [...chainSupportChains].sort(),
  );
  for (const chain of Object.keys(chainSupport)) {
    // Registry v4: a chain no profile lists is scoped to the
    // multichain-extended-wallet profile alone (the 74 expansion chains).
    const ids = chainToProfiles.get(chain) ?? ['multichain-extended-wallet'];
    const entry = chainSupport[chain];
    assert.ok(entry, `chainSupport must cover ${chain}`);
    assert.deepEqual(
      [...entry.profiles].sort(),
      [...ids].sort(),
      chainToProfiles.has(chain)
        ? `chainSupport.${chain}.profiles must match the profiles listing ${chain}`
        : `chainSupport.${chain}.profiles must be ["multichain-extended-wallet"]`,
    );
    for (const operation of V2_OPERATIONS) {
      assert.ok(
        Object.hasOwn(entry.operations, operation),
        `chainSupport.${chain}.operations.${operation} must be present`,
      );
      assert.ok(
        V2_STATUSES.has(entry.operations[operation]),
        `chainSupport.${chain}.operations.${operation} must have a recognised v2 status`,
      );
    }
  }
});

test('Registry v2: a profile without operations is rejected', async (t) => {
  const dir = makeFixture(t);
  mutateRegistry(dir, 'profiles', (profiles) => {
    delete profiles[0].operations;
  });
  const { errors } = await validateAll(dir);
  assert.ok(errors.length > 0, 'Expected a missing-operations error');
  assertErrorMentions(errors, 'operations');
});

test('Registry v2: chainSupport naming the wrong profiles is rejected', async (t) => {
  const dir = makeFixture(t);
  const filename = path.join(dir, 'capabilities.json');
  const document = readJson(filename);
  document.chainSupport.btc.profiles = ['web-wallet'];
  fs.writeFileSync(filename, `${JSON.stringify(document, null, 2)}\n`, 'utf8');
  const { errors } = await validateAll(dir);
  assert.ok(errors.length > 0, 'Expected a chainSupport profiles-mismatch error');
  assertErrorMentions(errors, 'btc');
});

test('Registry v2: version 1 is rejected', async (t) => {
  const dir = makeFixture(t);
  const filename = path.join(dir, 'capabilities.json');
  const document = readJson(filename);
  document.version = 1;
  fs.writeFileSync(filename, `${JSON.stringify(document, null, 2)}\n`, 'utf8');
  const { errors } = await validateAll(dir);
  assert.ok(errors.length > 0, 'Expected a version-1 error');
  assertErrorMentions(errors, 'version');
});

test('T46: implemented/missing overlap is rejected', async (t) => {
  const fixture = makeRepoFixture(t);
  mutateFixtureProfile(fixture, 'web-wallet', (profile) => {
    assert.ok(profile.implemented.includes('receive-QR display'));
    profile.missing = [...profile.missing, 'receive-QR display'];
  });
  const { errors } = await validateAll(fixture.registry, undefined, fixture.root);
  assert.ok(
    errors.some((error) => /both implemented\[\] and missing\[\]/i.test(error)),
    `Expected an overlap error; received:\n${errors.join('\n') || '(none)'}`,
  );
});

test('T46: implemented must be an array of strings', async (t) => {
  const fixture = makeRepoFixture(t);
  mutateFixtureProfile(fixture, 'web-wallet', (profile) => {
    profile.implemented = 'send';
  });
  const { errors } = await validateAll(fixture.registry, undefined, fixture.root);
  assertErrorMentions(errors, 'web-wallet');
});

test('T46: coordinated wrong engine versions are rejected by the tool pin', async (t) => {
  const fixture = makeRepoFixture(t);
  mutateRegistry(fixture.registry, 'profiles', (profiles) => {
    for (const profile of profiles) profile.engine.version = '4.9.1';
  });
  mutateRegistry(fixture.registry, 'engines', (entries) => {
    for (const entry of entries) {
      if (typeof entry.name === 'string' && entry.name.includes('Trust Wallet Core')) {
        entry.revision = '4.9.1';
      }
    }
  });
  const { errors } = await validateAll(fixture.registry, undefined, fixture.root);
  assert.ok(
    errors.some((error) => error.includes("does not match the apps/web pin '4.11.1'")),
    `Expected a pin-mismatch error; received:\n${errors.join('\n') || '(none)'}`,
  );
});

test('T46: a non-exact tool pin is rejected', async (t) => {
  const fixture = makeRepoFixture(t, { pin: '^4.11.1' });
  const { errors } = await validateAll(fixture.registry, undefined, fixture.root);
  assert.ok(
    errors.some((error) => /exact X\.Y\.Z/i.test(error)),
    `Expected a non-exact-pin error; received:\n${errors.join('\n') || '(none)'}`,
  );
});

test('C-M39: the recorded Android engine split passes validation', async (t) => {
  // The android-wallet profile runs the 4.8.4 AAR by owner decision
  // (register M-04 gated), not the 4.10.0 web pin — the fixture
  // copies the real registry, so this asserts the live split.
  const fixture = makeRepoFixture(t);
  const { errors } = await validateAll(fixture.registry, undefined, fixture.root);
  assert.ok(
    !errors.some((error) => error.includes('engine.version')),
    `Expected no engine-version error; received:\n${errors.join('\n') || '(none)'}`,
  );
});

test('C-M39: a drifted Android engine version is rejected against the recorded engine', async (t) => {
  const fixture = makeRepoFixture(t);
  mutateRegistry(fixture.registry, 'profiles', (profiles) => {
    for (const profile of profiles) {
      if (profile.id === 'android-wallet') profile.engine.version = '4.9.1';
    }
  });
  const { errors } = await validateAll(fixture.registry, undefined, fixture.root);
  assert.ok(
    errors.some((error) => error.includes("does not match the recorded Android engine '4.8.4'")),
    `Expected a recorded-Android-engine error; received:\n${errors.join('\n') || '(none)'}`,
  );
});

test('T46: a missing profile prompt file is rejected', async (t) => {
  const fixture = makeRepoFixture(t);
  fs.rmSync(path.join(fixture.root, 'ai', 'prompts', 'create-web-wallet.md'));
  const { errors } = await validateAll(fixture.registry, undefined, fixture.root);
  assertErrorMentions(errors, 'create-web-wallet.md');
});

test('T46: a missing profile file is rejected', async (t) => {
  const fixture = makeRepoFixture(t);
  fs.rmSync(path.join(fixture.root, 'ai', 'profiles', 'web-wallet.md'));
  const { errors } = await validateAll(fixture.registry, undefined, fixture.root);
  assertErrorMentions(errors, 'ai/profiles/web-wallet.md');
});

test('T46 re-audit: a symlinked profile file pointing outside is rejected', async (t) => {
  const fixture = makeRepoFixture(t);
  const outside = path.join(fixture.root, 'outside.md');
  fs.writeFileSync(outside, '# outside\n', 'utf8');
  const link = path.join(fixture.root, 'ai', 'profiles', 'web-wallet.md');
  fs.rmSync(link);
  fs.symlinkSync(outside, link, 'file');
  const { errors } = await validateAll(fixture.registry, undefined, fixture.root);
  assertErrorMentions(errors, 'ai/profiles/web-wallet.md');
});

// F-01 (Phase 4): capability drift — the live CHAINS capabilities must
// agree with registry/capabilities.json chainSupport. The positive case
// runs against the real repo (the generator reads the real TS sources);
// the skip case runs against a root with no web toolchain.
test("F-01: validateCapabilityDrift reports no drift on the real repo", async () => {
  const drift = await validateCapabilityDrift(registryDir, repoRoot);
  assert.equal(drift.skipped, false, drift.reason ?? "not skipped");
  assert.deepEqual(drift.errors, []);
});

test("F-01: validateCapabilityDrift skips with a reason when the web toolchain is absent", async () => {
  const empty = fs.mkdtempSync(path.join(os.tmpdir(), "bawa-no-web-"));
  const drift = await validateCapabilityDrift(path.join(empty, "registry"), empty);
  assert.equal(drift.skipped, true);
  assert.match(drift.reason, /cannot load the Android-registry generator/);
  fs.rmSync(empty, { recursive: true, force: true });
});
