import { describe, test } from 'node:test';
import assert from 'node:assert/strict';
import { spawnSync } from 'node:child_process';
import { readFileSync } from 'node:fs';
import { join } from 'node:path';
import { fileURLToPath } from 'node:url';

const repoRoot = fileURLToPath(new URL('../', import.meta.url));

function read(relativePath) {
  return readFileSync(join(repoRoot, relativePath), 'utf8');
}

function git(...args) {
  const result = spawnSync('git', args, {
    cwd: repoRoot,
    encoding: 'utf8',
  });
  const diagnostic =
    `git ${args.join(' ')} failed:\n${result.stderr ?? ''}` +
    (result.error ? `\n${result.error.message}` : '');

  assert.equal(result.status, 0, diagnostic);
  return result.stdout.trim();
}

describe('stale data', () => {
  test('engine pin matches the declared pin in both lockfiles', () => {
    // Web and tools adopted 4.11.1 together in launch-loop
    // iteration 32 (DECISIONS section 182). Android AAR stays 4.8.4.
    const pins = { 'tools/hdwallet-gen': '4.11.1', 'apps/web': '4.11.1' };
    for (const [directory, pin] of Object.entries(pins)) {
      const packagePath = `${directory}/package.json`;
      const manifest = JSON.parse(read(packagePath));

      assert.equal(
        manifest.dependencies?.['@trustwallet/wallet-core'],
        pin,
        `${packagePath} must pin @trustwallet/wallet-core to ${pin}`,
      );

      const lockPath = `${directory}/package-lock.json`;
      assert.ok(
        read(lockPath).includes(`"@trustwallet/wallet-core": "${pin}"`),
        `${lockPath} must contain the declared wallet-core pin`,
      );
    }
  });

  test('Doc 4 section 5 step-4 SHA names a real ancestor commit (staleness reported, not hidden)', () => {
    const head = git('rev-parse', 'HEAD');
    const guide = read('docs/mainnet/MAINNET-GUIDE.md');
    const match = guide.match(/git rev-parse HEAD\)" = "([0-9a-f]{40})"/);

    assert.ok(match, 'Doc 4 §5 step-4 SHA not found');
    const sha = match[1];

    git('merge-base', '--is-ancestor', sha, 'HEAD');

    if (sha !== head) {
      console.log(`INFO: Doc 4 §5 names ${sha} while HEAD is ${head}`);
    }
  });

  test('registry reviewed_at dates are present and parse as dates', () => {
    const now = Date.now();
    let oldest = null;

    function visit(value, location) {
      if (value === null || typeof value !== 'object') return;

      if (Object.hasOwn(value, 'reviewed_at')) {
        const reviewedAt = value.reviewed_at;
        const timestamp = Date.parse(reviewedAt);

        assert.ok(
          Number.isFinite(timestamp),
          `${location}: reviewed_at does not parse as a date: ${JSON.stringify(reviewedAt)}`,
        );
        assert.ok(
          timestamp <= now,
          `${location}: reviewed_at is in the future: ${JSON.stringify(reviewedAt)}`,
        );

        if (oldest === null || timestamp < oldest.timestamp) {
          oldest = { reviewedAt, timestamp, location };
        }
      }

      for (const [key, child] of Object.entries(value)) {
        visit(child, `${location}.${key}`);
      }
    }

    for (const path of [
      'registry/ui.json',
      'registry/engines.json',
      'registry/profiles.json',
    ]) {
      visit(JSON.parse(read(path)), path);
    }

    assert.ok(oldest, 'No registry reviewed_at dates found');
    console.log(
      `INFO: Oldest registry reviewed_at is ${oldest.reviewedAt} (${oldest.location})`,
    );
  });

  test('AGENTS records the hands-on-Muse-only rule', () => {
    const plan = read('AGENTS.md');

    // Owner order 2026-12-01 superseded the 2026-11-10 Astra-only rule:
    // Astra (gpt-6-astra) and Sol (gpt-6.1-sol) both left AgentRouter's
    // catalogue, so no Astra run can be commissioned. The programme is
    // hands-on Muse only — "Ignore both models, muse is best for now".
    // The 2026-11-10 order stays in the plan as the dated record of
    // what was superseded; the test pins the supersession, not the
    // superseded rule.
    assert.ok(
      plan.includes('SUPERSEDED (owner, 2026-12-01)'),
      'AGENTS must record that the earlier routing rule was superseded 2026-12-01',
    );
    assert.ok(
      plan.includes('hands-on Muse only'),
      'AGENTS must name the hands-on-Muse-only rule',
    );
  });

  test('Doc 4 section 16 QR verification does not claim Web has no encoder (M-30)', () => {
    const guide = read('docs/mainnet/MAINNET-GUIDE.md');

    assert.ok(
      !guide.includes('Web has no encoder'),
      'Doc 4 §16 must not claim Web has no encoder: the Web draft renders a receive QR (qrcode.react)',
    );

    const section = guide.slice(guide.indexOf('#### QR verification'));
    assert.ok(
      section.includes('neither implements scanning or decoding'),
      'Doc 4 §16 QR verification must state that neither draft scans/decodes',
    );
    assert.ok(
      section.includes('no round-trip evidence exists'),
      'Doc 4 §16 QR verification must state that no round-trip evidence exists',
    );
  });

  test('Doc 4 section 21 M-30–M-34 dispositions hold (T12)', () => {
    const guide = read('docs/mainnet/MAINNET-GUIDE.md');

    function row(id, nextId) {
      const start = guide.indexOf(`### ${id} `);
      assert.ok(start !== -1, `Doc 4 §21 row ${id} not found`);
      const end = guide.indexOf(`### ${nextId} `, start);
      assert.ok(end !== -1, `Doc 4 §21 row after ${id} not found`);
      return guide.slice(start, end);
    }

    assert.ok(row('M-30', 'M-31').includes('**Status:** OPEN'), 'M-30 must stay OPEN');
    assert.ok(row('M-31', 'M-32').includes('**Status:** CLOSED'), 'M-31 must stay CLOSED');
    assert.ok(row('M-33', 'M-34').includes('RESOLVED'), 'M-33 must stay RESOLVED');
    assert.ok(row('M-34', 'M-35').includes('RESOLVED'), 'M-34 must stay RESOLVED');

    for (const id of ['M-30', 'M-31', 'M-32', 'M-33', 'M-34']) {
      assert.ok(
        row(id, id === 'M-34' ? 'M-35' : `M-${Number(id.slice(2)) + 1}`).includes('2026-11-12'),
        `Doc 4 §21 row ${id} must carry the dated 2026-11-12 T12 verification note`,
      );
    }
  });

  test('Doc 4 section 5 step-4 proof matches the section 4 pinned revision (M-33)', () => {
    const guide = read('docs/mainnet/MAINNET-GUIDE.md');
    const proof = guide.match(/git rev-parse HEAD\)" = "([0-9a-f]{40})"/);

    assert.ok(proof, 'Doc 4 §5 step-4 SHA not found');
    const step4Sha = proof[1];

    const pin = guide.match(/Use `Pr3eve6ti2o\/bawa` at `([0-9a-f]+)`/);
    assert.ok(pin, 'Doc 4 §4 pinned revision not found');
    assert.ok(
      step4Sha.startsWith(pin[1]),
      'Doc 4 §5 step-4 SHA must be the full SHA of the §4 pinned revision',
    );

    const lines = guide.match(/wc -l < README\.md \| tr -d ' '\)" = (\d+)/);
    assert.ok(lines, 'Doc 4 §5 step-4 README line count not found');
    const atSha = spawnSync(
      'git',
      ['show', `${step4Sha}:README.md`],
      { cwd: repoRoot, encoding: 'utf8' },
    );
    assert.equal(atSha.status, 0, 'git show of the step-4 SHA failed');
    assert.equal(
      atSha.stdout.split('\n').length - 1,
      Number(lines[1]),
      'Doc 4 §5 step-4 README line count must match README at the step-4 SHA',
    );
  });

  test('capability detector reports the engine ok on this tree', () => {
    // Iteration 34: the detector hardcoded wallet-core 4.9.3 and
    // exited 1 (engine mismatch) on a healthy 4.11.1 tree, while
    // docs/registry-maintenance.md tells maintainers to run it.
    const result = spawnSync(
      process.execPath,
      [join(repoRoot, 'ai/detect-capabilities.mjs')],
      { cwd: repoRoot, encoding: 'utf8' },
    );
    const jsonEnd = result.stdout.indexOf('\n\n');
    const report = JSON.parse(result.stdout.slice(0, jsonEnd === -1 ? undefined : jsonEnd));
    const toolsPin = JSON.parse(read('tools/hdwallet-gen/package.json'))
      .dependencies?.['@trustwallet/wallet-core'];
    assert.equal(report.engine.version, toolsPin);
    assert.equal(report.engine.status, 'ok', report.engine.detail);
  });

  test('present-tense pin claims name the current pins', () => {
    // Iteration 34 grouped pass. Dated snapshots and resolved rows
    // keep naming the pin they ran on; these files speak in the
    // present tense, so a stale pin here misleads a new builder.
    const stale = [
      'wallet-core` 4.9.3',
      '4.9.3 is the repository pin',
      'engine pin 4.9.3',
      'bip-utils==2.12.3',
      'bip-utils` 2.12.3',
      'cryptography` 50.0.2',
      '73 balance-verified',
    ];
    const presentTense = [
      'ARCHITECTURE.md',
      'CONTRIBUTING.md',
      'ai/profiles/web-wallet.md',
      'ai/profiles/web-minimal-starter.md',
      'ai/profiles/web-multichain-portfolio.md',
      'ai/profiles/web-merchant-receive.md',
      'ai/profiles/web-power-user.md',
      'docs/SECURITY-RELEASE-GATES.md',
      'docs/index.md',
      'docs/release-procedure.md',
      'docs/engine-reproducibility.md',
      'docs/FREE-PAID-GUIDE.md',
    ];
    for (const path of presentTense) {
      const text = read(path);
      for (const phrase of stale) {
        assert.ok(!text.includes(phrase), `${path} still says: ${phrase}`);
      }
    }
  });

  test('present-tense registry counts match the registry export', () => {
    // Iteration 35: ai/profiles/web-wallet.md and
    // ai/request-routing.md still carried the pre-expansion
    // registry counts (174 RPCs, 4 testnets, 66 balance /
    // 28 history verified) in the present tense, while the
    // export had moved to 191 / 56 / 94 / 34. The Android
    // bundled-copy figures (87 chains, 174 RPCs) are scoped
    // as bundled-copy figures and stay.
    const chains = JSON.parse(read('registry/chains.json'));
    const tokens = JSON.parse(read('registry/tokens.json'));
    const rpcs = chains.chains.reduce(
      (sum, chain) => sum + (chain.rpcEndpoints?.length ?? 0),
      0,
    );
    assert.equal(chains.chainCount, 95);
    assert.equal(rpcs, 191);
    assert.equal(chains.testnets.length, 56);
    assert.equal(tokens.tokenCount, 23);
    const stale = [
      '95 chains, 174 RPCs;',
      '174 RPCs, 4 testnets).',
      'history verified on 28 chains',
      'balances verified on 66 chains',
      // Iteration 36: the power-user prompt/profile carried
      // the same 28-chain history count in the present tense.
      'History is verified for 28 chains',
      'where verified (28 chains;',
    ];
    for (const path of [
      'ai/profiles/web-wallet.md',
      'ai/request-routing.md',
      'ai/prompts/create-web-power-user.md',
      'ai/profiles/web-power-user.md',
    ]) {
      const text = read(path);
      for (const phrase of stale) {
        assert.ok(!text.includes(phrase), `${path} still says: ${phrase}`);
      }
      if (
        path === 'ai/profiles/web-wallet.md' ||
        path === 'ai/request-routing.md'
      ) {
        assert.ok(text.includes('191 RPCs'), `${path} must name 191 RPCs`);
        assert.ok(
          text.includes('56 testnets'),
          `${path} must name 56 testnets`,
        );
      }
    }
  });

  test('present-tense Starknet/Kaspa capability and payable count are current', () => {
    // Iteration 37: docs/02-chains, the FAQ and the spec status
    // section still called Kaspa derive-only, Starknet
    // balance-adapter-less and the payable set 30 chains, after
    // both balance adapters landed on 2026-12-16 (33 payable,
    // Cardano the only derive-only chain, web pin 4.11.1).
    const stale = [
      '30-chain payable set',
      'one of the 30 chains on which Bawa can construct a payment',
      'Kaspa is likewise derive-only',
      'Cardano and Kaspa are in the app as derive-only',
      'balance and send still have no adapter',
      'Wallet Core 4.9.3, receive works',
      // Iteration 38: the FAQ tools answer and the build
      // skill still named 4.9.3 as the current pin.
      'Trust Wallet Core 4.9.3) and its Python tools',
      'the pin is 4.9.3',
      'engine version (4.9.3)',
      // Iteration 39: docs/14 present-tense pin instructions
      // still named 4.9.3 as matching tools and the web app.
      'wallet-core` to `4.9.3`, matching the repository tools',
      'Pin Trust Wallet Core to `4.9.3`, matching the repository tools',
      // Iteration 40: docs/README-FULL dependency rules still
      // named 4.10.0 as the pinned wallet-core.
      '@trustwallet/wallet-core 4.10.0',
    ];
    for (const path of [
      'docs/02-chains/README.md',
      'docs/FAQ.md',
      'docs/CREATE-THIS-SPEC.md',
      'docs/WALLET-BUILD-SKILL.md',
      'docs/14-wallet-app-implementation/README.md',
      'docs/README-FULL.md',
    ]) {
      const text = read(path);
      for (const phrase of stale) {
        assert.ok(!text.includes(phrase), path + ' still says: ' + phrase);
      }
    }
  });

});
