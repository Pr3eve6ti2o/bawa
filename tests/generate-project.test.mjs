// Regression tests for generate-project.mjs containment (F-23).
// A lexical prefix check is not enough: a symlinked ancestor may point
// outside the repo. These tests create symlinks inside generated/ (and
// remove them in finally) and assert the script refuses an escape while
// still accepting a symlink that stays inside the repo.
import { after, afterEach, beforeEach, describe, test } from 'node:test';
import assert from 'node:assert/strict';
import { spawnSync } from 'node:child_process';
import {
  existsSync,
  mkdirSync,
  mkdtempSync,
  readFileSync,
  readdirSync,
  rmSync,
  symlinkSync,
  unlinkSync,
  writeFileSync,
} from 'node:fs';
import { tmpdir } from 'node:os';
import { join } from 'node:path';
import { fileURLToPath } from 'node:url';

const repoRoot = fileURLToPath(new URL('../', import.meta.url));
const generatedRoot = join(repoRoot, 'generated');

function runGenerate(args) {
  return spawnSync(process.execPath, ['scripts/generate-project.mjs', ...args], {
    cwd: repoRoot,
    encoding: 'utf8',
    timeout: 60_000,
  });
}

describe('generate-project containment (F-23)', () => {
  let outsideDir;
  let linkPath;
  let realDir;

  beforeEach(() => {
    outsideDir = mkdtempSync(join(tmpdir(), 'bawa-f23-outside-'));
    linkPath = join(generatedRoot, '__f23-test__');
    realDir = join(generatedRoot, '__f23-real__');
  });

  afterEach(() => {
    try {
      unlinkSync(linkPath);
    } catch {
      // Already removed or never created.
    }
    rmSync(realDir, { recursive: true, force: true });
    rmSync(outsideDir, { recursive: true, force: true });
  });

  test('a symlinked output component pointing outside the repo is refused', () => {
    mkdirSync(generatedRoot, { recursive: true });
    symlinkSync(outsideDir, linkPath, 'dir');
    const result = runGenerate(['web-wallet', '--out', linkPath, '--force']);
    assert.notEqual(result.status, 0, result.stdout + result.stderr);
    assert.match(result.stderr, /refusing to write outside/i);
    assert.deepEqual(
      readdirSync(outsideDir),
      [],
      'nothing must be written outside the repo',
    );
  });

  test('a symlinked output component staying inside the repo still works', () => {
    mkdirSync(generatedRoot, { recursive: true });
    mkdirSync(realDir, { recursive: true });
    symlinkSync(realDir, linkPath, 'dir');
    const result = runGenerate(['web-wallet', '--out', linkPath, '--force']);
    assert.equal(result.status, 0, result.stdout + result.stderr);
    assert.ok(
      existsSync(join(realDir, 'profile.json')),
      'files land in the real in-repo directory',
    );
    assert.ok(existsSync(join(realDir, 'README.md')));
  });

  test('a plain --out outside the repo is still refused', () => {
    const result = runGenerate(['web-wallet', '--out', outsideDir, '--force']);
    assert.notEqual(result.status, 0, result.stdout + result.stderr);
    assert.match(result.stderr, /refusing to write outside/i);
    assert.deepEqual(readdirSync(outsideDir), []);
  });
});

// Regression tests for generate-project.mjs secret-file exclusion
// (T49 F-01). The generator copies starter trees from the working copy,
// not from git, so .gitignore does not stop a local secret file (.env,
// keystore material, seed backups) from being shipped inside a
// generated project. Planted contents are inert fake-only text, never
// real secrets. Every planted file is removed in afterEach, even when
// a test fails.
describe('generate-project secret-file exclusion (T49 F-01)', () => {
  // Paths relative to the starter root; the denylist must catch each
  // one at any depth, including nested and upper-case variants.
  const plantedWeb = [
    '.env',
    '.env.production',
    '.ENV.upper',
    'secrets/token.txt',
    'src/__t49-nested__/.env',
    'release.jks',
    'src/__t49-nested__/.npmrc',
    'cert.pem',
    '__t49-test__.key',
    'id_rsa_test',
    'seed.enc.json.bak.2026-01-01T00-00-00.0123456789abcdef',
    'seed.enc.json.bak',
    '.environment.ts',
    '.env.example',
    '__t49-control__.txt',
  ];
  const plantedAndroid = [
    'keystore.properties',
    'app/release.keystore',
    'secrets/token.txt',
    '__t49-control__.txt',
  ];
  const webOut = join(generatedRoot, '__t49-web__');
  const androidOut = join(generatedRoot, '__t49-android__');
  const linkPath = join(repoRoot, 'apps', 'web', '__t49-link__');

  // One planted path is a real tracked file (apps/web/.env.example):
  // planting overwrites it, so unplant must restore the original
  // bytes, not delete it — deleting it left the tree dirty and the
  // quality-gates secret-scan reporting it unreadable (CI run
  // 48851317367). Backups are keyed by absolute path.
  const plantedBackups = new Map();
  const PLANTED_TEXT = 'T49-TEST-ONLY-NOT-A-SECRET\n';

  function plant(starter, relPaths) {
    for (const rel of relPaths) {
      const path = join(repoRoot, 'apps', starter, rel);
      mkdirSync(join(path, '..'), { recursive: true });
      if (!plantedBackups.has(path)) {
        plantedBackups.set(
          path,
          existsSync(path) ? readFileSync(path, 'utf8') : null,
        );
      }
      writeFileSync(path, PLANTED_TEXT, 'utf8');
    }
  }

  function unplant(starter, relPaths) {
    for (const rel of relPaths) {
      const path = join(repoRoot, 'apps', starter, rel);
      if (!plantedBackups.has(path)) {
        // Sweep before planting (beforeEach): only exact planted text
        // from a crashed previous run is removed; a real tracked
        // file at a planted path is left alone.
        try {
          if (existsSync(path) && readFileSync(path, 'utf8') === PLANTED_TEXT) {
            unlinkSync(path);
          }
        } catch {
          // Already removed or never created.
        }
        continue;
      }
      const backup = plantedBackups.get(path);
      try {
        if (backup === null || backup === undefined) {
          unlinkSync(path);
        } else {
          writeFileSync(path, backup, 'utf8');
        }
      } catch {
        // Already removed or never created.
      }
    }
    rmSync(join(repoRoot, 'apps', starter, 'secrets'), { recursive: true, force: true });
    rmSync(join(repoRoot, 'apps', starter, 'src', '__t49-nested__'), { recursive: true, force: true });
  }

  // A killed run (timeout, SIGKILL) leaves planted secret-shaped files
  // in the REAL starter tree — afterEach never runs. So beforeEach
  // sweeps leftovers from any crashed previous run first, and the
  // file-level after() hook fails loudly if anything is left after the
  // suite, instead of silently leaving secret-shaped files in the repo.
  function assertNoPlantedLeft() {
    const leftovers = [];
    for (const [starter, relPaths] of [
      ['web', plantedWeb],
      ['android', plantedAndroid],
    ]) {
      for (const rel of relPaths) {
        const path = join(repoRoot, 'apps', starter, rel);
        // A path that existed before planting (the tracked
        // .env.example) is restored by unplant, not a leftover; it
        // only counts if its bytes are still the planted text.
        const backup = plantedBackups.get(path);
        if (
          existsSync(path) &&
          (backup === null ||
            backup === undefined ||
            readFileSync(path, 'utf8') !== backup)
        ) {
          leftovers.push(join('apps', starter, rel));
        }
      }
    }
    if (existsSync(linkPath)) leftovers.push(join('apps', 'web', '__t49-link__'));
    assert.equal(
      leftovers.length,
      0,
      'planted test files left in the real tree (a previous run was killed?): ' + leftovers.join(', '),
    );
  }

  beforeEach(() => {
    // Sweep leftovers from a crashed previous run before planting.
    unplant('web', plantedWeb);
    unplant('android', plantedAndroid);
    try {
      unlinkSync(linkPath);
    } catch {
      // No leftover symlink from a crashed run.
    }
    plant('web', plantedWeb);
    plant('android', plantedAndroid);
  });

  after(() => {
    assertNoPlantedLeft();
  });

  afterEach(() => {
    try {
      unlinkSync(linkPath);
    } catch {
      // Already removed or never created.
    }
    unplant('web', plantedWeb);
    unplant('android', plantedAndroid);
    rmSync(webOut, { recursive: true, force: true });
    rmSync(androidOut, { recursive: true, force: true });
  });

  test('web generation excludes planted secret files but copies normal files', () => {
    const result = runGenerate(['web-wallet', '--out', webOut]);
    assert.equal(result.status, 0, result.stdout + result.stderr);
    for (const rel of plantedWeb) {
      if (rel === '__t49-control__.txt' || rel === '.environment.ts' || rel === '.env.example') continue;
      assert.equal(
        existsSync(join(webOut, rel)),
        false,
        'planted file must not reach the generated project: ' + rel,
      );
    }
    assert.equal(existsSync(join(webOut, 'secrets')), false);
    // B6 (2026-12-24): the starter .npmrc itself is denied in the
    // copy (it can carry registry credentials); the generator writes
    // back only the two allowlisted safe install settings. Assert
    // the generated file is exactly those two lines -- no comments,
    // registry or auth lines from the starter cross over. The nested
    // planted src/__t49-nested__/.npmrc is still excluded outright
    // by the loop above.
    assert.equal(
      readFileSync(join(webOut, '.npmrc'), 'utf8'),
      'engine-strict=true\nignore-scripts=true\n',
      'generated .npmrc must hold only the allowlisted safe settings',
    );
    assert.equal(
      existsSync(join(webOut, '__t49-control__.txt')),
      true,
      'ordinary files must still be copied',
    );
    assert.equal(
      existsSync(join(webOut, '.environment.ts')),
      true,
      'a source file merely starting with .env must still be copied',
    );
    assert.equal(
      existsSync(join(webOut, '.env.example')),
      true,
      'the documented .env.example template must still be copied',
    );
    assert.ok(existsSync(join(webOut, 'profile.json')));
    assert.ok(existsSync(join(webOut, 'README-starter.md')));
    assert.ok(existsSync(join(webOut, 'index.html')));
  });

  test('android generation excludes planted secret files but copies normal files', () => {
    const result = runGenerate(['android-wallet', '--out', androidOut]);
    assert.equal(result.status, 0, result.stdout + result.stderr);
    for (const rel of plantedAndroid) {
      if (rel === '__t49-control__.txt') continue;
      assert.equal(
        existsSync(join(androidOut, rel)),
        false,
        'planted file must not reach the generated project: ' + rel,
      );
    }
    assert.equal(existsSync(join(androidOut, 'secrets')), false);
    assert.equal(
      existsSync(join(androidOut, '__t49-control__.txt')),
      true,
      'ordinary files must still be copied',
    );
    assert.ok(existsSync(join(androidOut, 'profile.json')));
    assert.ok(existsSync(join(androidOut, 'README-starter.md')));
    assert.ok(existsSync(join(androidOut, 'app', 'src', 'main', 'AndroidManifest.xml')));
  });

  test('a symlink inside a starter fails the run instead of being copied', () => {
    symlinkSync(join(repoRoot, 'apps', 'web', '.env'), linkPath, 'file');
    const result = runGenerate(['web-wallet', '--out', webOut]);
    assert.notEqual(result.status, 0, result.stdout + result.stderr);
    assert.match(result.stderr, /unsafe source entry/i);
  });
});

// Phase 8: wallet templates. A template profile's generation writes its
// registry `template` object into the generated copy as template.json
// (replacing the starter default), and the generated README names the
// template; a non-template profile keeps the starter default.
describe('generate-project wallet templates (Phase 8)', () => {
  const templateProfiles = [
    {
      id: 'web-minimal-starter',
      name: 'Minimal starter',
      chains: ['eth'],
      allowedChains: ['eth'],
      features: { send: true, swap: false, priceAlerts: false, addressBook: false, multiAccount: false, watchOnly: true },
    },
    {
      id: 'web-multichain-portfolio',
      name: 'Multi-chain portfolio',
      chains: 'curated',
      allowedChains: 'curated',
      features: { send: true, swap: false, priceAlerts: false, addressBook: false, multiAccount: false, watchOnly: true },
    },
    {
      id: 'web-merchant-receive',
      name: 'Merchant receive-only',
      chains: 'curated',
      allowedChains: 'curated',
      features: { send: false, swap: false, priceAlerts: false, addressBook: false, multiAccount: false, watchOnly: true },
    },
    {
      id: 'web-power-user',
      name: 'Power user',
      chains: 'all',
      allowedChains: 'all',
      features: { send: true, swap: true, priceAlerts: true, addressBook: true, multiAccount: true, watchOnly: true },
    },
  ];
  const outs = templateProfiles.map((profile) => join(generatedRoot, '__p8-' + profile.id + '__'));

  afterEach(() => {
    for (const out of outs) rmSync(out, { recursive: true, force: true });
    rmSync(join(generatedRoot, '__p8-web-wallet__'), { recursive: true, force: true });
  });

  for (const [index, profile] of templateProfiles.entries()) {
    test(profile.id + ' writes its template.json and names the template in the README', () => {
      const out = outs[index];
      const result = runGenerate([profile.id, '--out', out]);
      assert.equal(result.status, 0, result.stdout + result.stderr);
      const written = JSON.parse(readFileSync(join(out, 'template.json'), 'utf8'));
      assert.equal(written.id, profile.id);
      assert.equal(written.name, profile.name);
      assert.deepEqual(written.chains, profile.chains);
      assert.deepEqual(written.allowedChains, profile.allowedChains);
      assert.deepEqual(written.features, profile.features);
      const manifest = JSON.parse(readFileSync(join(out, 'profile.json'), 'utf8'));
      assert.equal(manifest.id, profile.id);
      assert.deepEqual(manifest.template, written);
      const readme = readFileSync(join(out, 'README.md'), 'utf8');
      assert.match(readme, /## Template/);
      assert.ok(readme.includes(profile.id), 'README must name the template');
      assert.ok(existsSync(join(out, 'README-starter.md')));
    });
  }

  test('web-wallet keeps the starter default template and has no Template section', () => {
    const out = join(generatedRoot, '__p8-web-wallet__');
    const result = runGenerate(['web-wallet', '--out', out]);
    assert.equal(result.status, 0, result.stdout + result.stderr);
    const written = JSON.parse(readFileSync(join(out, 'template.json'), 'utf8'));
    assert.equal(written.id, 'web-wallet');
    assert.equal(written.name, 'Bawa web wallet (full)');
    assert.equal(written.chains, 'curated');
    assert.equal(written.allowedChains, 'all');
    assert.deepEqual(written.features, {
      send: true, swap: true, priceAlerts: true,
      addressBook: true, multiAccount: true, watchOnly: true,
    });
    const readme = readFileSync(join(out, 'README.md'), 'utf8');
    assert.doesNotMatch(readme, /## Template/);
  });
});
