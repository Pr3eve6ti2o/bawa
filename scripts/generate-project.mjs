#!/usr/bin/env node
// generate-project.mjs — generate a differentiated wallet project for one
// registry profile.
//
// Usage: node scripts/generate-project.mjs <profile-id> [--out <dir>] [--force]
// Default output: generated/<profile-id> under the repo root. The output
// is a starter or CLI scaffold, never a complete wallet: see the generated
// README for the implemented capabilities, missing components, supported
// chains and verification status of the profile.
//
// Hand-applied by the coordinator from the prescribed design (acceptance
// programme, 2026-11-10): Astra stalled twice on this file (2 x 600s kills,
// 0 output), so the coordinator wrote it directly and verified it
// first-hand, per the A-3 precedent. The verify/derive templates it copies
// were likewise written and verified by hand (7/7 checks).
import { spawnSync } from 'node:child_process';
import {
  copyFileSync,
  cpSync,
  existsSync,
  lstatSync,
  mkdirSync,
  readFileSync,
  readdirSync,
  realpathSync,
  rmSync,
  statSync,
  writeFileSync,
} from 'node:fs';
import { dirname, isAbsolute, join, relative, resolve, sep } from 'node:path';
import { fileURLToPath } from 'node:url';
import { validateAll } from './validate-registry.mjs';

const repoRoot = resolve(dirname(fileURLToPath(import.meta.url)), '..');
const generatedRoot = join(repoRoot, 'generated');

// V-11: derivation paths come from the registry (registry/chains.json),
// not a hard-coded 4-chain map: the multichain-extended profile's nine
// chains rendered "(undefined)". derivationTemplate is
// "m/84'/0'/{account}'/0/{index}" — account 0, index i. Chains with no
// template get an honest note instead of a fabricated path: TON keeps its
// generation-only marker (m/44'/607'/0'), SOL has no template in the
// registry (its path is fully-hardened Ed25519, one address per wallet).
const registryChains = JSON.parse(
  readFileSync(join(repoRoot, 'registry', 'chains.json'), 'utf8'),
);
const PATHS = {};
for (const chain of registryChains.chains ?? []) {
  PATHS[chain.id] = chain.derivationTemplate
    ? chain.derivationTemplate.replace('{account}', '0').replace('{index}', 'i')
    : chain.id === 'ton'
      ? "m/44'/607'/0' generation-only"
      : null;
}

function usageError(message) {
  console.error('Usage: node scripts/generate-project.mjs <profile-id> [--out <dir>] [--force]');
  if (message) console.error('generate-project: ' + message);
  return 2;
}

// F-23: resolve the REAL destination before any mutation. A lexical
// prefix check on the unresolved path is not enough: an ancestor of
// the target may be a symlink pointing outside the repo, and the
// writes below would follow it. Resolve the nearest existing ancestor
// (symlinks included) and re-append the not-yet-existing tail, so the
// path actually written is the path that is checked.
function resolveContained(target) {
  let ancestor = target;
  while (!existsSync(ancestor)) {
    const parent = dirname(ancestor);
    if (parent === ancestor) break; // filesystem root
    ancestor = parent;
  }
  const realAncestor = realpathSync(ancestor);
  const tail = relative(ancestor, target);
  return tail ? join(realAncestor, tail) : realAncestor;
}

// T49 F-01: shared denylist for the starter-copy filters. A generated
// project is distributed as a new wallet project, so anything that can
// hold a secret must never be copied out of the starter tree: .env files
// and the secret dirs/file types the root .gitignore already excludes
// (.gitignore does NOT stop this generator — it copies from the working
// copy, not from git). The check runs on EVERY path part, at any depth,
// so a secret nested under src/ or res/ is excluded too. Symlinks and
// non-file/non-directory entries are refused outright (fail closed):
// a symlink inside a starter could point at a secret outside it, and
// cpSync would otherwise copy the link into the generated project.
// The .env pattern matches `.env` and `.env.<suffix>` only — NOT
// `.environment.ts` or other source files that merely start with
// `.env` (C5 re-audit: the looser /^\.env/ also dropped harmless
// `.env.example` templates and could silently drop source files).
// `.env.example` itself is a documented template, not a secret file,
// so it is explicitly allowed through (C6 re-audit); anything
// sensitive inside such a template is the secret-scan gate's job.
const deniedEntry = (name) => {
  if (/^\.env\.example$/i.test(name)) return false;
  return (
    /^\.env($|\.)/i.test(name) ||
    /^(secrets|seed-backup|keystore\.properties)$/i.test(name) ||
    /^\.npmrc$/i.test(name) ||
    /\.(pem|key)$/i.test(name) ||
    /^id_rsa/i.test(name) ||
    // Phase 4, F-08: the bare `.bak` suffix is denied too — the old
    // pattern required a trailing dot, so `seed.enc.json.bak` (no
    // suffix after .bak) slipped through while `seed.enc.json.bak.1`
    // was caught.
    /\.enc\.json\.bak(\.|$)/i.test(name) ||
    /\.(enc\.json|jks|keystore)$/i.test(name)
  );
};

// B6 (2026-12-24): .npmrc is denied in the starter copy because it can
// carry registry credentials, but dropping it entirely also dropped the
// safe install settings (engine-strict, ignore-scripts), so generated
// projects installed with lifecycle scripts enabled. Write back only
// those two allowlisted boolean settings, read from the starter's own
// .npmrc; every other line (registry, auth, comments) never crosses.
const SAFE_NPMRC_KEYS = ['engine-strict', 'ignore-scripts'];
function writeSafeNpmrc(sourceDir, outDir) {
  let text;
  try {
    text = readFileSync(join(sourceDir, '.npmrc'), 'utf8');
  } catch {
    return;
  }
  const lines = [];
  for (const key of SAFE_NPMRC_KEYS) {
    const m = text.match(new RegExp('^' + key + '\\s*=\\s*(true|false)\\s*$', 'm'));
    if (m) lines.push(key + '=' + m[1]);
  }
  if (lines.length) {
    writeFileSync(join(outDir, '.npmrc'), lines.join('\n') + '\n', 'utf8');
  }
}

function starterFilter(source, excludedNames, excludedPaths = []) {
  return (src) => {
    const rel = relative(source, resolve(src));
    if (rel === '') return true;
    const parts = rel.split(sep);
    if (isAbsolute(rel) || parts.includes('..')) {
      throw new Error('generate-project: source outside starter: ' + src);
    }
    if (
      parts.some(deniedEntry) ||
      parts.some((part) => excludedNames.includes(part)) ||
      excludedPaths.includes(parts.join('/'))
    ) {
      return false;
    }
    // Errors propagate: never allow an entry that cannot be inspected.
    const entry = lstatSync(src);
    if (entry.isSymbolicLink() || (!entry.isFile() && !entry.isDirectory())) {
      throw new Error('generate-project: unsafe source entry: ' + src);
    }
    return true;
  };
}

// T49 F-01 (C5 re-audit): the filter above skips lstat for the starter
// root itself (rel === ''), so a symlinked apps/web or apps/android
// directory would pass the filter and the copy could follow it to an
// unfiltered tree. Validate the root once, before any copy: it must be
// a real directory, not a symlink.
function assertStarterRoot(source) {
  const entry = lstatSync(source);
  if (entry.isSymbolicLink() || !entry.isDirectory()) {
    throw new Error('generate-project: unsafe starter root: ' + source);
  }
}

function baseCommit() {
  try {
    const result = spawnSync('git', ['rev-parse', 'HEAD'], {
      cwd: repoRoot,
      encoding: 'utf8',
      timeout: 10000,
    });
    return result.status === 0 ? result.stdout.trim() : '';
  } catch {
    return '';
  }
}

function countFiles(dir) {
  let count = 0;
  for (const entry of readdirSync(dir)) {
    const path = join(dir, entry);
    if (statSync(path).isDirectory()) count += countFiles(path);
    else count += 1;
  }
  return count;
}

function bulletList(items) {
  return items.map((item) => '- ' + item).join('\n');
}

function readmeFor(profile) {
  // implemented/missing come from the registry entry; fall back to a
  // conservative, platform-aware derivation for any profile that omits
  // them (the schema does not require the lists).
  const fallbackImplemented = {
    cli: ['Derivation primitives via the repository tools (see security notes)'],
    web: [
      'In-browser HD wallet creation (BIP-39 24 words, empty passphrase) with password-protected encrypted local vault (AES-256-GCM, PBKDF2 600k) and recovery confirmation reproducing identical addresses',
      'Watch-only address derivation in the browser for BTC/ETH/TRX via wallet-core WASM',
      '23 screens with honest loading/empty/stale/locked/gate-failed/error states',
      'Receive-QR display',
      'Import of extended public keys only',
      'Read-only mainnet balances and transaction history via per-chain adapters',
      'Live prices via the CoinGecko provider (ADR-0007)',
      'Offline send: transaction construction (plan-transfer) and local signing via wallet-core AnySigner for all four chains, with post-sign verification for BTC/ETH/TRX',
      'Mainnet broadcast for EVM chains (live Send since 2026-11-29, owner order; broadcastSigned submits through the EVM adapter and reports \'unsupported\' for the other chains)',
    ],
    android: [
      'Full self-custodial wallet (com.bawa.wallet): create/import on device, Argon2id + Keystore AES-GCM vault, biometric unlock, auto-lock',
      'Send, swap, history, prices, NFTs, approvals, watch-only; 29 EVM built-ins + custom networks and the non-EVM set in apps/android/README.md',
      '49-screen Compose UI; Trust Wallet Core 4.8.4 AAR in app/libs (SHA-256 pinned)',
      'No backend, no embedded API keys; keyless public endpoints only',
    ],
  };
  const fallbackMissing = {
    cli: ['send', 'sign', 'broadcast', 'balances', 'prices', 'history'],
    web: ['broadcast for the BTC/TRX/TON adapters (EVM broadcast is implemented)'],
    android: ['ZEC send (receive-only)', 'proven BTC broadcast', 'funded mainnet proof for the 2026-12-24 merge'],
  };
  const implemented = Array.isArray(profile.implemented)
    ? profile.implemented
    : fallbackImplemented[profile.platform];
  const missing = Array.isArray(profile.missing)
    ? profile.missing
    : fallbackMissing[profile.platform];
  const chains = profile.chains
    .map((chain) => '- ' + chain + ' (' + (PATHS[chain] ?? 'no derivation template in registry') + ')')
    .join('\n');
  const scope =
    profile.platform === 'cli'
      ? 'a CLI scaffold for the `' + profile.id + '` profile: its derivation primitives are verified through the repository tools, but the wallet product itself is not built'
      : profile.platform === 'android'
        ? 'the full Bawa Android wallet for the `' + profile.id + '` profile (merged 2026-12-24): self-custodial create/import/restore, vault, send and swap, with the limits listed below'
        : 'a starter for the `' + profile.id + '` profile: implemented and verified within its documented scope, not a complete wallet';
  const howTo =
    profile.platform === 'cli'
      ? 'Verify the generated project with `node verify.mjs` (derives the published fixture addresses and asserts them exact, including the R-01 invalid-point rejection). Derive an address with `node derive.mjs <chain> <xpub> [index]`. Generate fresh test wallets with the repository tools: `node ../../tools/hdwallet-gen/generate.js` (interactive, needs a controlling terminal) and `python3 ../../tools/make_wallet.py`.'
      : profile.platform === 'web'
        ? 'Install dependencies with `npm ci`, build with `npm run build`, run the tests with `npx vitest run`. The wallet-core WASM file is copied into `public/` by the prebuild step; never commit it. The starter\'s own README is preserved as `README-starter.md` in this directory. This copy still depends on the repository checkout for `@bawa/contracts` (a local `file:` dependency).'
        : 'Build with `./gradlew assembleDebug` and run the unit tests with `./gradlew testDebugUnitTest` (needs `JAVA_HOME` pointing at JDK 17 and `ANDROID_HOME` pointing at an Android SDK with platform 36). The starter\'s own README is preserved as `README-starter.md` in this directory.';
  // V-10: the boundary strings were Step-3-era (no price feed, no AAR,
  // testnet-only, no signing code anywhere). They now state the Step-6
  // state per platform; the CLI scaffold never had a price feed or a
  // network stack, so its boundaries stay the conservative ones.
  const boundaries =
    profile.platform === 'web'
      ? [
          '- Mainnet only. Testnet addresses are rejected as wrong-network.',
          '- Offline send and signing exist in this starter; broadcast is implemented for EVM chains only (live Send since 2026-11-29).',
          '- Read-only mainnet balances and transaction history exist in this starter via per-chain adapters; prices come from the CoinGecko provider (ADR-0007).',
          '- Secrets (mnemonics, seeds, private keys, private extended keys) never leave the trusted key/vault boundary and never enter adapters, UI state, logs or telemetry.',
        ]
      : profile.platform === 'android'
        ? [
            '- Mainnet first (ADR-0003); testnet is shown only where the registry lists it.',
            '- Send/swap signing is on-device; nothing broadcasts without the user confirming in the app. ZEC is receive-only and BTC broadcast is unproven (apps/android/README.md).',
            '- Live balances, prices and transaction history via public providers; no provider receives secrets.',
            '- Secrets (mnemonics, seeds, private keys, private extended keys) never leave the trusted key/vault boundary and never enter adapters, UI state, logs or telemetry.',
          ]
        : [
            '- Mainnet derivation primitives via the repository tools.',
            '- No send, sign or broadcast code exists in this project.',
            '- No balances, prices or transaction history: no provider is selected.',
            '- Secrets (mnemonics, seeds, private keys, private extended keys) never leave the trusted key/vault boundary and never enter adapters, UI state, logs or telemetry.',
          ];
  return [
    '# Generated ' + profile.id,
    '',
    '## What this is',
    '',
    'This is ' + scope + '.',
    '',
    '## Implemented capabilities',
    '',
    bulletList(implemented),
    '',
    '## Missing components',
    '',
    bulletList(missing),
    '',
    '## Supported chains',
    '',
    chains,
    '',
    '## Verification status',
    '',
    'Status: `' + profile.status + '`. ' +
      'The implemented capabilities above are backed by the recorded first-hand evidence for this profile; the missing components are not implemented.',
    '',
    ...(profile.template
      ? [
          '## Template',
          '',
          'This profile is a wallet template. The generator wrote its ' +
            'configuration into `template.json` in this directory: chain set ' +
            '`' + templateChainSummary(profile.template) + '` and features ' +
            templateFeatureSummary(profile.template) + '. The app reads that file at build time: ' +
            'a fresh vault enables the template chains by default, and each switched-off ' +
            'feature is hidden from the sidebar, the mobile bottom nav and the dashboard, ' +
            'with its route rendering the template notice instead of the screen. ' +
            'A stored enabled-chains list still wins over the template default; the template ' +
            'never changes derivation, signing or broadcast policy.',
          '',
        ]
      : []),
    '## How to build and verify',
    '',
    howTo,
    '',
    '## Boundaries',
    '',
    ...boundaries,
    '',
  ].join('\n');
}

// Phase 8: one-line summaries of a template configuration for the
// generated README. Unknown shapes fall back to the full wallet.
// The counts come from their sources of truth, not literals: 'all'
// from registry/chains.json (loaded above as registryChains),
// 'curated' from the app's DEFAULT_ENABLED_CHAINS in
// apps/web/src/wallet/tokens.ts (the curated list lives there; this
// generator cannot import TS, so it counts the array literal — a
// missing or unparseable export fails loudly instead of emitting a
// stale count).
function countCuratedChains() {
  const source = readFileSync(
    join(repoRoot, 'apps', 'web', 'src', 'wallet', 'tokens.ts'),
    'utf8',
  );
  const match =
    /export const DEFAULT_ENABLED_CHAINS[^=]*=\s*\[([\s\S]*?)\];/.exec(source);
  if (!match) {
    throw new Error(
      'generate-project: DEFAULT_ENABLED_CHAINS not found in apps/web/src/wallet/tokens.ts',
    );
  }
  const ids = match[1].match(/'[^']+'/g) ?? [];
  if (ids.length === 0) {
    throw new Error(
      'generate-project: DEFAULT_ENABLED_CHAINS parsed as empty',
    );
  }
  return ids.length;
}

const CURATED_CHAIN_COUNT = countCuratedChains();

function templateChainSummary(template) {
  const chains = template?.chains;
  if (chains === 'all')
    return `all ${(registryChains.chains ?? []).length} chains`;
  if (chains === 'curated')
    return `the ${CURATED_CHAIN_COUNT} curated chains`;
  if (Array.isArray(chains)) return chains.join(', ');
  return `the ${CURATED_CHAIN_COUNT} curated chains`;
}

function templateFeatureSummary(template) {
  const features = template?.features;
  if (features === null || typeof features !== 'object' || Array.isArray(features)) {
    return '(all features on)';
  }
  const off = Object.entries(features)
    .filter(([, enabled]) => enabled === false)
    .map(([feature]) => feature);
  return off.length === 0 ? '(all features on)' : '(off: ' + off.join(', ') + ')';
}

function main() {
  const [profileId, ...args] = process.argv.slice(2);
  let outDir = null;
  let force = false;
  for (let i = 0; i < args.length; i++) {
    if (args[i] === '--force' && !force) {
      force = true;
    } else if (
      args[i] === '--out' &&
      outDir === null &&
      args[i + 1]?.trim() &&
      !args[i + 1].startsWith('--')
    ) {
      outDir = resolve(args[++i]);
    } else {
      return usageError('expected [--out <dir>] [--force]');
    }
  }
  if (!profileId) return usageError('a profile id is required');

  // T46: validate the registry before consuming profile metadata.
  // A separate quality gate does not protect a direct invocation.
  const registryCheck = validateAll(
    join(repoRoot, 'registry'),
    undefined,
    repoRoot,
  );
  if (registryCheck.errors.length > 0) {
    for (const error of registryCheck.errors) {
      console.error(`generate-project: ${error}`);
    }
    return 1;
  }

  const profiles = JSON.parse(
    readFileSync(join(repoRoot, 'registry', 'profiles.json'), 'utf8'),
  );
  const profile = profiles.find((entry) => entry?.id === profileId);
  if (!profile) {
    return usageError('unknown profile id: ' + profileId);
  }

  const target = outDir ?? join(generatedRoot, profileId);
  // Guard: only generated/ descendants or an explicit --out under the
  // repo root are allowed. Refuse both roots themselves. The check runs
  // on the REAL paths (F-23): a symlinked ancestor pointing outside
  // the repo must refuse even when the lexical path looks inside.
  const realRepoRoot = realpathSync(repoRoot);
  const realGeneratedRoot = resolveContained(generatedRoot);
  const realTarget = resolveContained(target);
  const insideGenerated = realTarget.startsWith(realGeneratedRoot + sep);
  const insideRepo = realTarget.startsWith(realRepoRoot + sep);
  if (realTarget === realGeneratedRoot) {
    return usageError('refusing to write to generated/ itself: ' + target);
  }
  if ((!insideGenerated && !(outDir && insideRepo)) || realTarget === realRepoRoot) {
    return usageError('refusing to write outside generated/ or the repo: ' + target);
  }
  // All writes below use the resolved path, so they land exactly where
  // the containment check validated.
  const out = realTarget;

  if (existsSync(out)) {
    let nonEmpty;
    try {
      nonEmpty = readdirSync(out).length > 0;
    } catch {
      return usageError('refusing to overwrite a non-directory or unreadable target: ' + target);
    }

    if (nonEmpty) {
      if (!force) {
        return usageError('refusing to overwrite a non-empty target without --force: ' + target);
      }

      let generatorOwned = false;
      if (insideGenerated) {
        try {
          const marker = JSON.parse(
            readFileSync(join(out, 'profile.json'), 'utf8'),
          );
          generatorOwned = marker?.generator === 'scripts/generate-project.mjs';
        } catch {
          // Missing, unreadable or invalid manifests do not establish ownership.
        }
      }

      if (!generatorOwned) {
        return usageError(
          'refusing --force: target is not generator-owned inside generated/: ' + target,
        );
      }
    }

    rmSync(out, { recursive: true, force: true });
  }
  mkdirSync(out, { recursive: true });

  const manifest = {
    ...profile,
    generatedAt: new Date().toISOString(),
    baseCommit: baseCommit(),
    generator: 'scripts/generate-project.mjs',
  };
  const readme = readmeFor(profile);

  if (profile.platform === 'cli') {
    writeFileSync(join(out, 'profile.json'), JSON.stringify(manifest, null, 2) + '\n', 'utf8');
    writeFileSync(join(out, 'README.md'), readme, 'utf8');
    writeFileSync(
      join(out, 'package.json'),
      JSON.stringify(
        {
          name: 'bawa-generated-' + profileId,
          private: true,
          type: 'module',
          engines: { node: '>=22 <23' },
          scripts: { verify: 'node verify.mjs', derive: 'node derive.mjs' },
        },
        null,
        2,
      ) + '\n',
      'utf8',
    );
    copyFileSync(
      join(repoRoot, 'scripts', 'generate-templates', 'verify.mjs'),
      join(out, 'verify.mjs'),
    );
    copyFileSync(
      join(repoRoot, 'scripts', 'generate-templates', 'derive.mjs'),
      join(out, 'derive.mjs'),
    );
    writeSafeNpmrc(repoRoot, out);
  } else if (profile.platform === 'web') {
    const source = join(repoRoot, 'apps', 'web');
    assertStarterRoot(source);
    cpSync(source, out, {
      recursive: true,
      filter: starterFilter(source, ['node_modules', 'dist'], ['public/wallet-core.wasm']),
    });
    writeSafeNpmrc(source, out);
    // Phase 8: a template profile's configuration replaces the copied
    // default template.json, so the generated copy builds as that
    // template. Profiles without a template keep the starter default
    // (the full wallet). The file is validated again at build time by
    // src/wallet/template.ts, which falls back to the full wallet on
    // any unrecognised value.
    if (profile.template !== null && typeof profile.template === 'object') {
      writeFileSync(
        join(out, 'template.json'),
        JSON.stringify(profile.template, null, 2) + '\n',
        'utf8',
      );
    }
    writeFileSync(join(out, 'profile.json'), JSON.stringify(manifest, null, 2) + '\n', 'utf8');
    copyFileSync(join(out, 'README.md'), join(out, 'README-starter.md'));
    writeFileSync(join(out, 'README.md'), readme, 'utf8');
  } else if (profile.platform === 'android') {
    const source = join(repoRoot, 'apps', 'android');
    assertStarterRoot(source);
    cpSync(source, out, {
      recursive: true,
      filter: starterFilter(source, ['build', '.gradle', 'local.properties']),
    });
    writeFileSync(join(out, 'profile.json'), JSON.stringify(manifest, null, 2) + '\n', 'utf8');
    copyFileSync(join(out, 'README.md'), join(out, 'README-starter.md'));
    writeFileSync(join(out, 'README.md'), readme, 'utf8');
  } else {
    return usageError('unsupported platform for profile ' + profileId + ': ' + profile.platform);
  }

  console.log(out);
  console.log('generate-project: ' + countFiles(out) + ' files');
  return 0;
}

try {
  process.exitCode = main();
} catch (error) {
  console.error(
    'generate-project: ' + (error instanceof Error ? error.message : String(error)),
  );
  process.exitCode = 1;
}
